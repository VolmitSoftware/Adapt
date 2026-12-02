package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** A styled projectile in flight. */
@ApiStatus.Experimental
public interface Bolt {
  EntityRef entity();

  boolean active();

  void steer(Vec3 velocity);

  /** Turns toward {@code target} by at most {@code degreesPerTick} until it hits or the target is gone. */
  void home(EntityRef target, double degreesPerTick);

  void remove();
}
