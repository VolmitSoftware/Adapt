package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/** A movable body and a set of held keys for kernel tests. */
public final class KernelFixture {
  private KernelFixture() {
  }

  /** A body whose collision answers come from {@code solid}, tested against the offset it is asked about. */
  public static final class Body implements MotionBody {
    public boolean onGround = true;
    public boolean sprinting;
    public Vec3 velocity = Vec3.ZERO;
    public Vec3 position = Vec3.ZERO;
    public Fluid fluid = Fluid.NONE;
    public Predicate<Vec3> solid = (Vec3 offset) -> false;

    @Override
    public Vec3 position() {
      return position;
    }

    @Override
    public Vec3 velocity() {
      return velocity;
    }

    @Override
    public boolean onGround() {
      return onGround;
    }

    @Override
    public boolean sprinting() {
      return sprinting;
    }

    @Override
    public Fluid fluid() {
      return fluid;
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
      return solid.test(new Vec3(dx, dy, dz));
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return 0.0D;
    }
  }

  /** Keys held and pressed this tick, looking along +X unless changed. */
  public static final class Input implements MotionInput {
    public final Set<VanillaAction> down = EnumSet.noneOf(VanillaAction.class);
    public final Set<VanillaAction> pressed = EnumSet.noneOf(VanillaAction.class);
    public final Set<Id> bindingsPressed = new HashSet<>();
    public float forward;
    public float strafe;
    public Vec3 look = new Vec3(1.0D, 0.0D, 0.0D);

    @Override
    public boolean down(VanillaAction action) {
      return down.contains(action) || pressed.contains(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return pressed.contains(action);
    }

    @Override
    public boolean released(VanillaAction action) {
      return false;
    }

    @Override
    public boolean down(Id binding) {
      return bindingsPressed.contains(binding);
    }

    @Override
    public boolean pressed(Id binding) {
      return bindingsPressed.contains(binding);
    }

    @Override
    public boolean released(Id binding) {
      return false;
    }

    @Override
    public float forward() {
      return forward;
    }

    @Override
    public float strafe() {
      return strafe;
    }

    @Override
    public Vec3 look() {
      return look;
    }

    @Override
    public long tick() {
      return 0L;
    }
  }
}
