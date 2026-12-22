package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;

/** Armor arithmetic matching vanilla 1.20.1 to 26.x, whose armor and toughness formula has not changed. */
public final class CombatMath {
  private static final int SEARCH_STEPS = 60;

  private CombatMath() {
  }

  /**
   * Raises the hit so that after the vanilla armor step it lands as {@code share} of its pre-armor damage unreduced
   * plus the rest reduced. Resistance, protection enchantments and absorption still apply afterwards. Call at HIGH;
   * callers cap {@code share} with their own player share against players.
   */
  public static void pierce(EntityDamageEvent e, double share) {
    double part = Math.max(0D, Math.min(1D, share));
    if (part <= 0D || e.ignoreReductions() || !(e.entity() instanceof LivingRef victim)
        || !victim.hasAttribute(Attributes.ARMOR)) {
      return;
    }
    double armor = victim.attributeValue(Attributes.ARMOR);
    double toughness = victim.hasAttribute(Attributes.ARMOR_TOUGHNESS)
        ? victim.attributeValue(Attributes.ARMOR_TOUGHNESS) : 0D;
    double damage = e.damage();
    double wanted = (part * damage) + ((1D - part) * armorReduced(damage, armor, toughness));
    if (armor <= 0D || wanted <= armorReduced(damage, armor, toughness)) {
      return;
    }
    // Armor keeps at least a fifth of any hit, so five times the wanted damage always reaches it.
    double low = damage;
    double high = wanted * 5D;
    for (int i = 0; i < SEARCH_STEPS; i++) {
      double middle = (low + high) * 0.5D;
      if (armorReduced(middle, armor, toughness) < wanted) {
        low = middle;
      } else {
        high = middle;
      }
    }
    e.setDamage(high);
  }

  /** {@code damage} after armor and toughness alone, as vanilla computes it. */
  public static double armorReduced(double damage, double armor, double toughness) {
    double effective = Math.max(armor / 5D, armor - ((4D * damage) / (toughness + 8D)));
    return damage * (1D - (Math.min(20D, effective) / 25D));
  }
}
