package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * A shockwave's look: it reaches {@code radius} in {@code travelTicks} with a ground ripple and block-top bounce
 * scaled by {@code strength}. A non-null {@code direction} limits it to a cone of {@code coneDegrees} total width
 * around that horizontal direction; null is a full ring. Damage and knockback stay with the caller.
 */
@ApiStatus.Experimental
public record ShockSpec(double radius, double strength, int travelTicks, @Nullable PlayerRef cause,
                        @Nullable Vec3 direction, double coneDegrees) {
  /** A full ring. */
  public ShockSpec(double radius, double strength, int travelTicks, @Nullable PlayerRef cause) {
    this(radius, strength, travelTicks, cause, null, 360.0D);
  }

  public ShockSpec cone(Vec3 towards, double degrees) {
    return new ShockSpec(radius, strength, travelTicks, cause, towards, degrees);
  }
}
