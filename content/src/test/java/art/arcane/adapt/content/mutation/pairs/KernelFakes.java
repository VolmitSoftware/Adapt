package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/** Bodies and inputs for kernel tests. */
public final class KernelFakes {
  public static final MotionInput IDLE = new Idle();

  private KernelFakes() {
  }

  public static MotionBody body(Vec3 velocity, boolean onGround, double ledge) {
    return new Body(velocity, onGround, MotionBody.Fluid.NONE, ledge);
  }

  public static MotionBody swimming(Vec3 velocity) {
    return new Body(velocity, false, MotionBody.Fluid.WATER, 0.5D);
  }

  private record Body(Vec3 velocity, boolean onGround, Fluid fluid, double ledge) implements MotionBody {
    @Override
    public Vec3 position() {
      return Vec3.ZERO;
    }

    @Override
    public boolean sprinting() {
      return false;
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
    public Id blockAt(double dx, double dy, double dz) {
      return Id.minecraft("air");
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return ledge <= maxDrop ? ledge : -1.0D;
    }
  }

  private static final class Idle implements MotionInput {
    @Override
    public boolean down(VanillaAction action) {
      return false;
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return false;
    }

    @Override
    public boolean released(VanillaAction action) {
      return false;
    }

    @Override
    public boolean down(Id binding) {
      return false;
    }

    @Override
    public boolean pressed(Id binding) {
      return false;
    }

    @Override
    public boolean released(Id binding) {
      return false;
    }

    @Override
    public float forward() {
      return 0.0F;
    }

    @Override
    public float strafe() {
      return 0.0F;
    }

    @Override
    public Vec3 look() {
      return new Vec3(0.0D, 0.0D, 1.0D);
    }

    @Override
    public long tick() {
      return 0L;
    }
  }
}
