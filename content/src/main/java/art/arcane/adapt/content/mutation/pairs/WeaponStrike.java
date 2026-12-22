package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * A hit an ability lands with a weapon in the attacker's name: a share of the attacker's attack damage plus the weapon's
 * damage enchantments, its Fire Aspect and its Knockback. It is ability damage, so melee readers skip it, and the
 * weapon pays no durability.
 */
public final class WeaponStrike {
  /** Fire Aspect burn per level, as vanilla sets it. */
  public static final int FIRE_TICKS_PER_LEVEL = 80;
  /** Knockback speed per enchantment level, in blocks per tick, as vanilla adds it. */
  public static final double KNOCKBACK_PER_LEVEL = 0.5D;

  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");

  private WeaponStrike() {
  }

  /**
   * Strikes {@code target} for {@code share} of the attacker's attack damage ({@code playerShare} against a player) plus
   * {@link EnchantBoost#damageBonus(ItemRef, LivingRef)}. {@code push} is added to the target's velocity, with the
   * weapon's Knockback added along its horizontal heading. False and nothing done when the target may not be harmed.
   */
  public static boolean strike(PairAbility<?> owner, PlayerRef attacker, LivingRef target, ItemRef weapon,
                               double share, double playerShare, Vec3 push) {
    if (target.isDead() || !target.isValid() || !TargetRules.harmable(owner, attacker, target)) {
      return false;
    }
    double part = target instanceof PlayerRef ? playerShare : share;
    double amount = Math.max(0D, part) * attacker.attributeValue(Attributes.ATTACK_DAMAGE)
        + EnchantBoost.damageBonus(weapon, target);
    if (!(amount > 0D)) {
      return false;
    }
    AbilityDamage.deal(target, amount, attacker);
    int fire = level(weapon, FIRE_ASPECT);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * FIRE_TICKS_PER_LEVEL));
    }
    Vec3 velocity = push;
    int knockback = level(weapon, KNOCKBACK);
    Vec3 heading = new Vec3(push.x(), 0D, push.z());
    if (knockback > 0 && heading.lengthSquared() > 1.0E-6D) {
      velocity = velocity.add(heading.normalize().multiply(knockback * KNOCKBACK_PER_LEVEL));
    }
    if (velocity.lengthSquared() > 0D) {
      target.setVelocity(target.velocity().add(velocity));
    }
    return true;
  }

  private static int level(ItemRef weapon, Id enchantment) {
    return weapon == null || weapon.isEmpty() ? 0 : weapon.enchantmentLevel(enchantment);
  }
}
