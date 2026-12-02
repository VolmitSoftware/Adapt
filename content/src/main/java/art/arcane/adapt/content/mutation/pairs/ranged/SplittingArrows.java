package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Axes, first ability: arrows strip armor in stacking layers as Sunder does, up to part of Sunder's
 * cap, and an arrow into a raised shield disables it as Shield Splitter does.
 */
public final class SplittingArrows extends PairAbility<SplittingArrows.Config> {
  private static final int TARGET_LIMIT = 256;
  private final Map<UUID, Layers> layers = new ConcurrentHashMap<>();

  public SplittingArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, maxStacks(level), 1);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.owner(e.damager(), getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || target.uuid().equals(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    if (target instanceof PlayerRef defender && defender.isBlocking()) {
      defender.setCooldown(ArrowShots.SHIELD, byLevel(getConfig().shieldTicksByLevel, use.level()));
      cue(defender, new FxCue(RangedPairCues.SPLITTING_ARROWS, FxArgs.builder().flag("shield", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.4D));
      return Outcome.INSTANT;
    }
    long now = AdaptApi.clock().tick();
    if (layers.size() > TARGET_LIMIT) {
      layers.values().removeIf((Layers held) -> now - held.tick() > getConfig().fadeTicks);
    }
    Layers before = layers.get(target.uuid());
    int stacks = Math.min(maxStacks(use.level()), (before == null || now - before.tick() > getConfig().fadeTicks ? 0 : before.stacks()) + 1);
    layers.put(target.uuid(), new Layers(stacks, now));
    ArrowShots.layer(target, RangedFidelity.LAYER_SUNDER, stacks, getConfig().fadeTicks);
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "sunder", Attributes.ARMOR, -stacks * getConfig().armorPerStack,
        AttributeOperation.ADD_VALUE, getConfig().fadeTicks);
    cue(target, new FxCue(RangedPairCues.SPLITTING_ARROWS, FxArgs.builder().integer("stacks", stacks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 3 + stacks, 0.3D));
    return Outcome.INSTANT;
  }

  private int maxStacks(int level) {
    return Math.max(1, (int) Math.round(getConfig().sunderCap * byLevel(getConfig().capShareByLevel, level)));
  }

  private record Layers(int stacks, long tick) {
  }

  @ConfigDescription("Arrows strip armor in Sunder layers and disable raised shields as Shield Splitter does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of Sunder's stack cap arrows reach at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    double[] capShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks a raised shield is disabled by an arrow at levels 1, 2 and 3.", impact = "Higher values keep shields down longer.")
    int[] shieldTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Sunder's stack cap the share applies to.", impact = "Higher values allow more layers at every level.")
    int sunderCap = 4;
    @ConfigDoc(value = "Armor points each layer strips.", impact = "Higher values make each layer bite deeper.")
    double armorPerStack = 1D;
    @ConfigDoc(value = "Ticks the layers last after the last arrow.", impact = "Higher values keep the armor stripped longer.")
    int fadeTicks = 100;
  }
}
