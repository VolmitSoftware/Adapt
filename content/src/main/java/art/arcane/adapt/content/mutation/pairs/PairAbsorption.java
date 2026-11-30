package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;

/**
 * Absorption a pair ability hands out. The game clamps absorption to the max absorption attribute, which is 0 without
 * an effect or modifier, so each grant first lifts that ceiling for {@link #TICKS}.
 */
public final class PairAbsorption {
  /** How long a grant's ceiling stays, as long as a golden apple's absorption. */
  public static final long TICKS = 2400L;
  private static final String SLOT = "pair-absorption";

  private PairAbsorption() {
  }

  /** Sets the target's absorption to {@code absorption}, raising the ceiling {@code owner} keeps to hold it. */
  public static void set(PairAbility<?> owner, LivingRef target, double absorption) {
    double points = Math.max(0D, absorption);
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (target.hasAttribute(Attributes.MAX_ABSORPTION) || attributes.isEmulated(Attributes.MAX_ABSORPTION)) {
      attributes.applyTimed(target, owner.getId().toString(), SLOT, Attributes.MAX_ABSORPTION, points,
          AttributeOperation.ADD_VALUE, TICKS);
    }
    target.setAbsorption(points);
  }
}
