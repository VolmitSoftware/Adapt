package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Vanilla arrow damage of bows and crossbows, enchantments included. */
public final class RangedBows {
  static final Id CROSSBOW = Id.minecraft("crossbow");
  static final double BOW_FULL_DRAW_SPEED = 3.0D;
  static final double CROSSBOW_SPEED = 3.15D;
  private static final double ARROW_DAMAGE = 2.0D;
  private static final Id POWER = Id.minecraft("power");

  private RangedBows() {
  }

  /** What a fully drawn arrow from {@code bow} deals on a straight hit before armor and criticals; Power included. */
  public static double fullDrawDamage(ItemRef bow) {
    double speed = CROSSBOW.equals(bow.type()) ? CROSSBOW_SPEED : BOW_FULL_DRAW_SPEED;
    return Math.ceil(speed * arrowDamage(bow));
  }

  /** The base damage an arrow loosed from {@code bow} carries: 2, plus 0.5 per Power level and 0.5 with any Power. */
  static double arrowDamage(ItemRef bow) {
    int power = bow.enchantmentLevel(POWER);
    return power > 0 ? ARROW_DAMAGE + (0.5D * power) + 0.5D : ARROW_DAMAGE;
  }
}
