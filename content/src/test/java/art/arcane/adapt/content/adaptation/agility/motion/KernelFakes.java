package art.arcane.adapt.content.adaptation.agility.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/** A hand-built body and input for kernel tests. */
public final class KernelFakes {
  private KernelFakes() {
  }

  public static final class Body implements MotionBody {
    public Vec3 position = new Vec3(0.5D, 64.0D, 0.5D);
    public Vec3 velocity = Vec3.ZERO;
    public boolean onGround = true;
    public boolean sprinting;
    public Fluid fluid = Fluid.NONE;
    public WallContact wall;
    public Id feet = Id.minecraft("air");
    public Id floor = Id.minecraft("stone");
    public Predicate<Vec3> solid = (Vec3 offset) -> false;
    public boolean riding;
    public double ledge = -1.0D;

    @Override
    public boolean riding() {
      return riding;
    }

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
      return wall != null && wall.distance() <= reach ? Optional.of(wall) : Optional.empty();
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return dy < 0.0D ? floor : feet;
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return solid.test(new Vec3(dx, dy, dz));
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return ledge <= maxDrop ? ledge : -1.0D;
    }
  }

  public static final class Input implements MotionInput {
    public final Set<Id> down = new HashSet<>();
    public final Set<Id> pressed = new HashSet<>();
    public final Set<Id> released = new HashSet<>();
    public final Set<VanillaAction> actionsDown = new HashSet<>();
    public final Set<VanillaAction> actionsPressed = new HashSet<>();
    public Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
    public float forward;
    public float strafe;

    public Input press(Id binding) {
      pressed.add(binding);
      down.add(binding);
      return this;
    }

    public Input hold(Id binding) {
      down.add(binding);
      return this;
    }

    public Input release(Id binding) {
      down.remove(binding);
      pressed.remove(binding);
      released.add(binding);
      return this;
    }

    public Input action(VanillaAction action) {
      actionsDown.add(action);
      actionsPressed.add(action);
      return this;
    }

    @Override
    public boolean down(VanillaAction action) {
      return actionsDown.contains(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return actionsPressed.contains(action);
    }

    @Override
    public boolean released(VanillaAction action) {
      return false;
    }

    @Override
    public boolean down(Id binding) {
      return down.contains(binding);
    }

    @Override
    public boolean pressed(Id binding) {
      return pressed.contains(binding);
    }

    @Override
    public boolean released(Id binding) {
      return released.contains(binding);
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
