package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Swords, first ability: ore Veinminer breaks slowly hones you with Whetstone Ritual steps while a
 * sword rides your hotbar, up to a cap, at no level cost. The edge is a timed attack damage bonus on you.
 */
public final class WhetstoneVein extends PairAbility<WhetstoneVein.Config> {
  private static final String SLOT = "whetstone-vein";
  private static final int HOTBAR = 9;
  private final Map<UUID, Integer> ores = new ConcurrentHashMap<>();
  private final Map<UUID, Honed> steps = new ConcurrentHashMap<>();

  public WhetstoneVein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().oresPerStepByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxStepsByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.veinBreak(e) || !PickaxeVein.isOre(e.block().type()) || !swordOnHotbar(player)) {
      return;
    }
    int count = ores.merge(player.uuid(), 1, Integer::sum);
    if (count >= byLevel(getConfig().oresPerStepByLevel, level)) {
      ores.remove(player.uuid());
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ores.remove(e.player().uuid());
    steps.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!player.hasAttribute(Attributes.ATTACK_DAMAGE)) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().maxStepsByLevel, use.level());
    long now = System.currentTimeMillis();
    Honed before = steps.get(player.uuid());
    int honed = Math.min(cap, (before == null || before.until() < now ? 0 : before.steps()) + 1);
    steps.put(player.uuid(), new Honed(honed, now + (getConfig().edgeTicks * 50L)));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ATTACK_DAMAGE,
        honed * getConfig().damagePerStep, AttributeOperation.ADD_VALUE, getConfig().edgeTicks);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_WHETSTONE, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.SCRAPE, 6, 0, 0.3D, 0, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.4F, 1.5F));
    return Outcome.lasting(player, getConfig().edgeTicks);
  }

  record Honed(int steps, long until) {
  }

  static boolean swordOnHotbar(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isSword(item)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Ore Veinminer breaks hone you with Whetstone Ritual steps while a sword rides your hotbar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ores per honing step at levels 1, 2 and 3.", impact = "Lower values hone faster.")
    int[] oresPerStepByLevel = {12, 8, 4};
    @ConfigDoc(value = "Most honing steps at levels 1, 2 and 3.", impact = "Higher values allow a sharper edge.")
    int[] maxStepsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Attack damage each step adds.", impact = "Higher values make each step sharper.")
    double damagePerStep = 1D;
    @ConfigDoc(value = "Ticks the honed edge lasts after the last step.", impact = "Higher values keep the edge longer.")
    int edgeTicks = 2400;
  }
}
