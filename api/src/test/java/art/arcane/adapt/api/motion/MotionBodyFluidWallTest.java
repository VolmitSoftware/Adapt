package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotionBodyFluidWallTest {
  @Test
  void waterfallToTheEastIsAWallFacingWest() {
    Optional<WallContact> wall = new Body(1.0D).fluidWall(1.0D);
    assertTrue(wall.isPresent());
    assertEquals(new Vec3(-1.0D, 0.0D, 0.0D), wall.get().normal());
    assertTrue(wall.get().distance() >= 0.625D && wall.get().distance() <= 0.75D);
  }

  @Test
  void waterBeyondReachIsNoWall() {
    assertTrue(new Body(3.0D).fluidWall(1.0D).isEmpty());
  }

  /** Dry everywhere except water at and beyond {@code waterX} blocks east of the feet. */
  private record Body(double waterX) implements MotionBody {
    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return dx >= waterX ? Id.minecraft("water") : Id.minecraft("air");
    }

    @Override
    public Vec3 position() {
      return Vec3.ZERO;
    }

    @Override
    public Vec3 velocity() {
      return Vec3.ZERO;
    }

    @Override
    public boolean onGround() {
      return true;
    }

    @Override
    public boolean sprinting() {
      return false;
    }

    @Override
    public Fluid fluid() {
      return Fluid.NONE;
    }

    @Override
    public Pose pose() {
      return Pose.STANDING;
    }

    @Override
    public double width() {
      return 0.6D;
    }

    @Override
    public double height() {
      return 1.8D;
    }

    @Override
    public Orientation orientation() {
      return Orientation.WORLD;
    }

    @Override
    public Optional<WallContact> wallContact(double reach) {
      return Optional.empty();
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return -1.0D;
    }
  }
}
