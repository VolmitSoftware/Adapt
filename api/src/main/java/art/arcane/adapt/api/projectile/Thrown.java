package art.arcane.adapt.api.projectile;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** A thrown item or block in flight. */
@ApiStatus.Experimental
public interface Thrown {
  EntityRef entity();

  boolean active();

  /** Starts the return flight now. */
  void recall();

  void remove();

  /** Carries the player on the thrown entity in the riptide pose and sets them down where it lands. */
  default boolean carry(PlayerRef rider) {
    return false;
  }

  /** Turns the flight toward a new target, keeping its speed. */
  default boolean redirect(EntityRef target) {
    return false;
  }

  /** Replaces the flight velocity. */
  default boolean redirect(Vec3 velocity) {
    return false;
  }
}
