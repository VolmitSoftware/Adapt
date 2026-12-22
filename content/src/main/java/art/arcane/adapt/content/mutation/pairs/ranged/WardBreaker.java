package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

/**
 * Ranged leading Enchanting, second ability: fully drawn arrows and crossbow bolts cut through part of a mob's arrow
 * Protection, and each protective enchantment level it wears adds damage instead. Once per target every few seconds,
 * and never against players.
 */
public final class WardBreaker extends PairAbility<WardBreaker.Config> {
  private static final ProjectileMemo<Boolean> FULL = ProjectileMemo.create();
  private static final Id CROSSBOW = Id.minecraft("crossbow");
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id PROJECTILE_PROTECTION = Id.minecraft("projectile_protection");
  private static final Id BLAST_PROTECTION = Id.minecraft("blast_protection");
  private static final Id FIRE_PROTECTION = Id.minecraft("fire_protection");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final int MAX_PROTECTION_POINTS = 20;
  private static final double REDUCTION_PER_POINT = 0.04D;
  private static final int TARGET_LIMIT = 256;
  private final Map<UUID, Long> broken = new ConcurrentHashMap<>();

  public WardBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerLevelByLevel, level), 3), 1);
    statLore(v, byLevel(getConfig().pointsIgnoredByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    if (ArrowShots.fullDraw(e) || (e.bow() != null && CROSSBOW.equals(e.bow().type()))) {
      FULL.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || !FULL.has(arrow)
        || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || getActiveLevel(player) <= 0
        || TargetRules.claimed(target) || !TargetRules.harmable(this, player, target)
        || (wards(target)[0] <= 0 && boon(target) == null)) {
      return;
    }
    Long last = broken.get(target.uuid());
    if (last != null && AdaptApi.clock().tick() - last < getConfig().perTargetTicks) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  private @Nullable EffectInstance boon(LivingRef target) {
    for (String name : getConfig().stealableEffects) {
      EffectInstance effect = target.effect(Id.minecraft(name));
      if (effect != null) {
        return effect;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    if (broken.size() >= TARGET_LIMIT) {
      broken.values().removeIf((Long at) -> now - at >= getConfig().perTargetTicks);
    }
    broken.put(target.uuid(), now);
    EffectInstance stolen = boon(target);
    if (stolen != null && !TargetRules.isBoss(target)) {
      target.removeEffect(stolen.type());
      int ticks = byLevel(getConfig().stolenTicksByLevel, use.level());
      int span = stolen.durationTicks() == EffectInstance.INFINITE ? ticks : Math.min(stolen.durationTicks(), ticks);
      use.player().addEffect(EffectInstance.of(stolen.type(), Math.max(1, span), Math.min(stolen.amplifier(), 1)));
    }
    int[] worn = wards(target);
    int undone = Math.min(worn[1], byLevel(getConfig().pointsIgnoredByLevel, use.level()));
    double kept = 1D - (Math.min(MAX_PROTECTION_POINTS, worn[1]) * REDUCTION_PER_POINT);
    double keptAfter = 1D - (Math.min(MAX_PROTECTION_POINTS, worn[1] - undone) * REDUCTION_PER_POINT);
    double bonus = Math.min(getConfig().maxLevelsCounted, worn[0]) * byLevel(getConfig().damagePerLevelByLevel, use.level());
    e.setDamage((e.damage() / Math.max(0.2D, kept) * keptAfter) + bonus);
    cue(target, FxCue.of(RangedPairCues.WARD_BREAKER), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /**
   * Protective enchantment levels worn (the four Protection kinds), then the protection points they give against
   * arrows, where only Protection and Projectile Protection count.
   */
  private static int[] wards(LivingRef target) {
    int levels = 0;
    int points = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = target.equipment(slot);
      if (piece == null || piece.isEmpty()) {
        continue;
      }
      int general = piece.enchantmentLevel(PROTECTION);
      int projectile = piece.enchantmentLevel(PROJECTILE_PROTECTION);
      levels += general + projectile + piece.enchantmentLevel(BLAST_PROTECTION) + piece.enchantmentLevel(FIRE_PROTECTION);
      points += general + (projectile * 2);
    }
    return new int[]{levels, points};
  }

  @ConfigDescription("A full draw or crossbow bolt steals one beneficial effect from a mob. Protective enchantments on its armor lose strength and add damage to your shot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest borrowed enchantment in ticks.", impact = "Higher values extend stolen effects.")
    int[] stolenTicksByLevel = {100, 160, 240};
    @ConfigDoc(value = "Beneficial effects a charged shot can steal, in priority order.", impact = "Add effects to let arrows take them too.")
    List<String> stealableEffects = new ArrayList<>(List.of("resistance", "strength", "regeneration", "speed", "fire_resistance", "invisibility"));
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Protection points against arrows the shot ignores at levels 1, 2 and 3; Protection gives 1 per level and Projectile Protection 2.", impact = "Higher values cut through more armor enchantment.")
    int[] pointsIgnoredByLevel = {4, 6, 8};
    @ConfigDoc(value = "Damage each worn protective enchantment level adds at levels 1, 2 and 3.", impact = "Higher values punish heavily enchanted armor more.")
    double[] damagePerLevelByLevel = {0.25D, 0.375D, 0.5D};
    @ConfigDoc(value = "Most protective enchantment levels that add damage.", impact = "Higher values raise the bonus against fully enchanted sets.")
    int maxLevelsCounted = 8;
    @ConfigDoc(value = "Ticks before the same target can be broken again.", impact = "Lower values break the same target more often.")
    int perTargetTicks = 60;
  }
}
