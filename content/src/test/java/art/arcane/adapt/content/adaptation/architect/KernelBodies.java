package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A column of blocks and one tick of input, for kernel tests. */
final class KernelBodies {
  private KernelBodies() {
  }

  /** A body standing at feet height 0 with blocks by their whole-block offset from the feet. */
  static MotionBody column(Map<Integer, Id> blocks, Vec3 velocity, boolean onGround) {
    return new MotionBody() {
      @Override
      public Vec3 position() {
        return Vec3.ZERO;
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
        return blocks.getOrDefault((int) Math.floor(dy), Id.minecraft("air"));
      }

      @Override
      public boolean collides(double dx, double dy, double dz) {
        return false;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return -1.0D;
      }
    };
  }

  static Map<Integer, Id> blocks(Object... offsetsAndIds) {
    Map<Integer, Id> blocks = new HashMap<>();
    for (int index = 0; index < offsetsAndIds.length; index += 2) {
      blocks.put((Integer) offsetsAndIds[index], (Id) offsetsAndIds[index + 1]);
    }
    return blocks;
  }

  /** Input with these vanilla actions pressed this tick and a look straight ahead along +X. */
  static MotionInput pressing(Set<VanillaAction> pressed) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return pressed.contains(action);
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
        return new Vec3(1.0D, 0.0D, 0.0D);
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}
