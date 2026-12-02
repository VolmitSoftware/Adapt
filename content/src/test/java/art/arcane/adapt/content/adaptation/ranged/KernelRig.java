package art.arcane.adapt.content.adaptation.ranged;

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

/** A body and an input a kernel test sets by hand. */
public final class KernelRig {
  private KernelRig() {
  }

  public static final class Body implements MotionBody {
    public Vec3 position = Vec3.ZERO;
    public Vec3 velocity = Vec3.ZERO;
    public boolean onGround;
    public Fluid fluid = Fluid.NONE;
    public WallContact wall;
    public boolean drawingBow = true;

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
      return false;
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
      return Optional.ofNullable(wall);
    }

    @Override
    public boolean drawingBow() {
      return drawingBow;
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
      return maxDrop;
    }
  }

  public static final class Input implements MotionInput {
    public final Set<Id> down = new HashSet<>();
    public final Set<Id> pressed = new HashSet<>();
    public final Set<Id> released = new HashSet<>();
    public final Set<VanillaAction> actionsDown = new HashSet<>();
    public final Set<VanillaAction> actionsReleased = new HashSet<>();
    public float forward;
    public float strafe;
    public Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
    public long tick;

    /** Holds the binding for this tick. */
    public Input hold(Id binding) {
      released.remove(binding);
      down.add(binding);
      return this;
    }

    /** Lets go of the binding on this tick. */
    public Input release(Id binding) {
      down.remove(binding);
      released.add(binding);
      return this;
    }

    /** Holds the vanilla action for this tick. */
    public Input hold(VanillaAction action) {
      actionsReleased.remove(action);
      actionsDown.add(action);
      return this;
    }

    /** Lets go of the vanilla action on this tick. */
    public Input release(VanillaAction action) {
      actionsDown.remove(action);
      actionsReleased.add(action);
      return this;
    }

    public Input idle() {
      actionsDown.clear();
      actionsReleased.clear();
      down.clear();
      pressed.clear();
      released.clear();
      return this;
    }

    @Override
    public boolean down(VanillaAction action) {
      return actionsDown.contains(action);
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return false;
    }

    @Override
    public boolean released(VanillaAction action) {
      return actionsReleased.contains(action);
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
      return tick;
    }
  }
}
