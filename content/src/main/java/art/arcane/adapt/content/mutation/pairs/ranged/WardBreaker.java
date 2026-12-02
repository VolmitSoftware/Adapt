package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Enchanting, second ability: piercing arrows pass through Protection as if the armor were bare, and
 * each Protection level the target wears adds damage instead of taking it away.
 */
public final class WardBreaker extends PairAbility<WardBreaker.Config> {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id PROJECTILE_PROTECTION = Id.minecraft("projectile_protection");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final int MAX_PROTECTION_POINTS = 20;
  private static final double REDUCTION_PER_POINT = 0.04D;

  public WardBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerLevelByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || arrow.pierceLevel() <= 0
        || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0 || protection(target)[0] <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    int[] worn = protection(target);
    double kept = 1D - (Math.min(MAX_PROTECTION_POINTS, worn[1]) * REDUCTION_PER_POINT);
    double bare = e.damage() / Math.max(0.2D, kept);
    e.setDamage(bare + (worn[0] * byLevel(getConfig().damagePerLevelByLevel, use.level())));
    cue(target, FxCue.of(RangedPairCues.WARD_BREAKER), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** Protection levels worn, then the protection points they give against arrows. */
  private static int[] protection(LivingRef target) {
    int levels = 0;
    int points = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = target.equipment(slot);
      if (piece == null || piece.isEmpty()) {
        continue;
      }
      int general = piece.enchantmentLevel(PROTECTION);
      int projectile = piece.enchantmentLevel(PROJECTILE_PROTECTION);
      levels += general + projectile;
      points += general + (projectile * 2);
    }
    return new int[]{levels, points};
  }

  @ConfigDescription("Piercing arrows pass through Protection, and each Protection level worn adds damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Damage each worn Protection level adds at levels 1, 2 and 3.", impact = "Higher values punish heavily enchanted armor more.")
    double[] damagePerLevelByLevel = {0.5D, 0.75D, 1D};
  }
}
