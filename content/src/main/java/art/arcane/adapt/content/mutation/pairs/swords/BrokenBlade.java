package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Unarmed, third ability: when you put your sword away for bare hands or it breaks mid fight, Combo
 * Chain, which Unbroken Combo carries on a mutated line, starts with stacks on it.
 */
public final class BrokenBlade extends PairAbility<BrokenBlade.Config> {
  private static final double FIST_HEIGHT = 0.66D;
  private static final double FIST_SIDE = 0.33D;
  private static final double FIST_FORWARD = 0.20D;
  private final Map<UUID, Long> fighting = new ConcurrentHashMap<>();

  public BrokenBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stick"));
    requires(UnarmedComboChain.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null) {
      fighting.put(combat.attacker().uuid(), System.currentTimeMillis());
    }
    if (e.entity() instanceof PlayerRef victim && getActiveLevel(victim) > 0
        && SwordsKit.isSword(victim.inventory().mainHand())) {
      fighting.put(victim.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    lost(e.player(), e.item(), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    if (e.isCancelled()) {
      return;
    }
    ItemRef next = e.player().inventory().item(e.newSlot());
    if (next == null || next.isEmpty()) {
      lost(e.player(), e.player().inventory().item(e.previousSlot()), e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fighting.remove(e.player().uuid());
  }

  private void lost(PlayerRef player, @Nullable ItemRef item, Object cause) {
    if (!SwordsKit.isSword(item) || getActiveLevel(player) <= 0) {
      return;
    }
    Long lastFight = fighting.get(player.uuid());
    if (lastFight == null || System.currentTimeMillis() - lastFight > getConfig().fightMillis) {
      return;
    }
    fire(player, null, player.location(), false, cause);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    if (combo == null || !combo.isEnabled() || SwordsKit.level(player, UnarmedComboChain.ID) <= 0) {
      return Outcome.MISSED;
    }
    int stacks = byLevel(getConfig().stacksByLevel, use.level());
    long now = System.currentTimeMillis();
    if (combo.combo.stacks(player, getConfig().comboWindowMillis, now) >= stacks) {
      return Outcome.MISSED;
    }
    int reached = 0;
    for (int i = 0; i < stacks; i++) {
      reached = combo.combo.build(player, stacks, getConfig().comboWindowMillis, now);
    }
    fighting.remove(player.uuid());
    UnarmedComboChain.feedback(this, player, player.location().add(0, 1, 0), reached, stacks);
    boolean broke = context(PlayerItemBreakEvent.class) != null;
    Vec3 forward = LungeHelpers.facing(player).multiply(FIST_FORWARD);
    Vec3 main = FxAnchors.side(player, Hand.MAIN_HAND).multiply(FIST_SIDE).add(forward);
    Vec3 off = FxAnchors.side(player, Hand.OFF_HAND).multiply(FIST_SIDE).add(forward);
    cue(player, new FxCue(SwordsDeclarations.CUE_BROKEN_BLADE, FxArgs.builder().flag("broke", broke).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          if (broke) {
            fx.particle(Particles.CRIT, 8, main.x(), FIST_HEIGHT, main.z(), 0.15D, 0.1D);
          } else {
            fx.particle(Particles.WHITE_ASH, 3, main.x(), FIST_HEIGHT, main.z(), 0.05D, 0D)
                .particle(Particles.WHITE_ASH, 3, off.x(), FIST_HEIGHT, off.z(), 0.05D, 0D);
          }
        });
    if (broke) {
      SwordsPack.card(this, player.location().add(main.x(), FIST_HEIGHT, main.z()), player, PackLook.FRAGMENT, null, 0.2D, 6);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Putting your sword away for bare hands, or breaking it, mid fight starts Combo Chain with stacks on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo Chain stacks you start with at levels 1, 2 and 3.", impact = "Higher values make your fists hit harder at once.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long after your last sword hit given, or hit taken with a sword out, you still count as fighting, in milliseconds.", impact = "Higher values let a later swap still ready your fists.")
    long fightMillis = 5_000L;
    @ConfigDoc(value = "How long the head start shows on the combo timer, in milliseconds.", impact = "Display only; Combo Chain's own window keeps the stacks.")
    long comboWindowMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6000L, 4500L, 3000L};
    }
  }
}
