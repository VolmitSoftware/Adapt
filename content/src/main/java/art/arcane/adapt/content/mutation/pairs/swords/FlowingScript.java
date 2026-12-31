package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoOfKnowledge;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Enchanting, third ability: a Blade Flow run that lapses without you being hit pours its stacks
 * into the enchanted sword you fought with as Echo of Knowledge charge.
 */
public final class FlowingScript extends PairAbility<FlowingScript.Config> {
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

  public FlowingScript(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
    requires(TempestFlow.ID, EnchantingEchoOfKnowledge.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().chargePerStackByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    int stacks = SwordsKit.flowStacks(player);
    if (stacks <= 0 || SwordsKit.level(player, EnchantingEchoOfKnowledge.ID) <= 0) {
      runs.remove(player.uuid());
      return;
    }
    Run previous = runs.get(player.uuid());
    boolean wild = !Mutations.farmed(player, combat.target()) || (previous != null && previous.wild());
    Run run = new Run(previous == null ? 1L : previous.hit() + 1L, stacks, wild, player.inventory().heldSlot(),
        player.inventory().mainHand().type());
    runs.put(player.uuid(), run);
    AdaptApi.scheduler().runEntity(player, () -> lapse(player, run), getConfig().flowWindowMillis / 50L + 2L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && e.finalDamage() > 0D && !e.isCancelled()) {
      runs.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  private void lapse(PlayerRef player, Run run) {
    if (!runs.remove(player.uuid(), run) || !player.isOnline() || player.isDead() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), !run.wild(), run);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Run run = context(Run.class);
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if (run == null || player.inventory().heldSlot() != run.slot() || !SwordsKit.isSword(sword)
        || !run.sword().equals(sword.type())) {
      return Outcome.MISSED;
    }
    ItemRef charged = sword.copy();
    int gain = run.stacks() * byLevel(getConfig().chargePerStackByLevel, use.level());
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(charged, gain, Math.max(1, getConfig().chargeThreshold));
    if (!charge.changed()) {
      return Outcome.MISSED;
    }
    player.inventory().setMainHand(charged);
    if (charge.upgraded() != null) {
      EnchantingEchoes.announce(player, charge.upgraded());
    }
    Loc hand = SwordsPack.mainHand(player, 1.0D, 0.4D);
    Loc feet = player.location();
    double hx = hand.x() - feet.x();
    double hz = hand.z() - feet.z();
    FxArgs args = FxArgs.builder().integer("stacks", run.stacks()).flag("raised", charge.upgraded() != null).build();
    cue(player, new FxCue(SwordsPairCues.FLOWING_SCRIPT, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.ENCHANT, 8, hx, 1.0D, hz, 0.6D, 0D));
    SwordsPack.card(this, hand, player, PackLook.FLIGHT_ENCHANTING, null, 0.3D, 8);
    return Outcome.INSTANT;
  }

  private record Run(long hit, int stacks, boolean wild, int slot, Id sword) {
  }

  @ConfigDescription("A Blade Flow run that lapses unhit charges the enchanted sword in your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Echo of Knowledge charge per flow stack, at levels 1, 2 and 3.", impact = "Higher values raise the sword faster.")
    int[] chargePerStackByLevel = {2, 4, 6};
    @ConfigDoc(value = "Charge needed to raise one enchantment a level; match Echo of Knowledge.", impact = "Higher values make each raise take longer.")
    int chargeThreshold = 120;
    @ConfigDoc(value = "Milliseconds a flow run lasts after the last hit; match Tempest Flow's window.", impact = "Higher values wait longer before the run counts as ended.")
    long flowWindowMillis = 4_500L;
  }
}
