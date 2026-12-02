package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * One of the 24 gravity frames: the world direction that is down, and a quarter-turn count about it from 0 to 3.
 * {@link #WORLD} is the frame everything has without a shift.
 */
@ApiStatus.Experimental
public record Orientation(BlockFace downFace, int spin) {
  public static final Orientation WORLD = new Orientation(BlockFace.DOWN, 0);

  public Orientation {
    Objects.requireNonNull(downFace, "downFace");
    if (Math.abs(downFace.dx()) + Math.abs(downFace.dy()) + Math.abs(downFace.dz()) != 1) {
      throw new IllegalArgumentException("Down must be one of the six axis directions: " + downFace);
    }
    if (spin < 0 || spin > 3) {
      throw new IllegalArgumentException("spin must be 0 to 3");
    }
  }

  public Vec3 down() {
    return new Vec3(downFace.dx(), downFace.dy(), downFace.dz());
  }

  public Vec3 up() {
    return new Vec3(-downFace.dx(), -downFace.dy(), -downFace.dz());
  }

  public boolean isWorld() {
    return downFace == BlockFace.DOWN;
  }
}
