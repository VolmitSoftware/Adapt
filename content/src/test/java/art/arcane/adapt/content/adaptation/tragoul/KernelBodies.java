package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/** A still body and a single vanilla action press looking along +X, for kernel tests. */
final class KernelBodies {
  private KernelBodies() {
  }

  record Input(VanillaAction pressed) implements MotionInput {
    @Override
    public boolean down(VanillaAction action) {
      return action == pressed;
    }

    @Override
    public boolean pressed(VanillaAction action) {
      return action == pressed;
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
      return 0F;
    }

    @Override
    public float strafe() {
      return 0F;
    }

    @Override
    public Vec3 look() {
      return new Vec3(1D, 0D, 0D);
    }

    @Override
    public long tick() {
      return 0L;
    }
  }

  record Body(boolean onGround) implements MotionBody {
    @Override
    public Vec3 position() {
      return Vec3.ZERO;
    }

    @Override
    public Vec3 velocity() {
      return Vec3.ZERO;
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
    public Id blockAt(double dx, double dy, double dz) {
      return Id.minecraft("air");
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return -1D;
    }
  }
}
