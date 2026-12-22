package art.arcane.adapt.content.adaptation.rift;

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

/** A block grid, a 0.6 by 1.8 body in it, and the keys held this tick, for running kernels in tests. */
public final class KernelWorld implements MotionBody, MotionInput {
  private final Set<Long> solid = new HashSet<>();
  private final Set<Long> lava = new HashSet<>();
  private Vec3 position = Vec3.ZERO;
  private Vec3 velocity = Vec3.ZERO;
  private Vec3 look = new Vec3(1D, 0D, 0D);
  private boolean onGround = true;
  private Fluid fluid = Fluid.NONE;
  private final Set<Id> pressed = new HashSet<>();
  private final Set<Id> down = new HashSet<>();

  public KernelWorld solid(int x, int y, int z) {
    solid.add(key(x, y, z));
    return this;
  }

  public KernelWorld lava(int x, int y, int z) {
    lava.add(key(x, y, z));
    return this;
  }

  /** A floor of solid blocks at height {@code y} from {@code x0} to {@code x1}, three wide around z 0. */
  public KernelWorld floor(int x0, int x1, int y) {
    for (int x = x0; x <= x1; x++) {
      for (int z = -1; z <= 1; z++) {
        solid(x, y, z);
      }
    }
    return this;
  }

  public KernelWorld at(Vec3 feet) {
    this.position = feet;
    return this;
  }

  public KernelWorld moving(Vec3 value) {
    this.velocity = value;
    return this;
  }

  public KernelWorld looking(Vec3 value) {
    this.look = value;
    return this;
  }

  public KernelWorld airborne() {
    this.onGround = false;
    return this;
  }

  public KernelWorld in(Fluid value) {
    this.fluid = value;
    return this;
  }

  public KernelWorld press(Id binding) {
    pressed.add(binding);
    down.add(binding);
    return this;
  }

  public KernelWorld hold(Id binding) {
    pressed.remove(binding);
    down.add(binding);
    return this;
  }

  public KernelWorld release() {
    pressed.clear();
    down.clear();
    return this;
  }

  private static long key(int x, int y, int z) {
    return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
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
    return null;
  }

  @Override
  public Optional<WallContact> wallContact(double reach) {
    return Optional.empty();
  }

  @Override
  public Id blockAt(double dx, double dy, double dz) {
    long at = key((int) Math.floor(position.x() + dx), (int) Math.floor(position.y() + dy),
        (int) Math.floor(position.z() + dz));
    return lava.contains(at) ? Id.minecraft("lava") : solid.contains(at) ? Id.minecraft("stone") : Id.minecraft("air");
  }

  @Override
  public boolean collides(double dx, double dy, double dz) {
    double minX = position.x() + dx - 0.3D;
    double maxX = position.x() + dx + 0.3D;
    double minY = position.y() + dy;
    double maxY = position.y() + dy + 1.8D;
    double minZ = position.z() + dz - 0.3D;
    double maxZ = position.z() + dz + 0.3D;
    for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX - 1.0E-7D); x++) {
      for (int y = (int) Math.floor(minY); y <= (int) Math.floor(maxY - 1.0E-7D); y++) {
        for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ - 1.0E-7D); z++) {
          if (solid.contains(key(x, y, z))) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @Override
  public double ledgeBelow(double maxDrop) {
    return -1D;
  }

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
    return down.contains(binding);
  }

  @Override
  public boolean pressed(Id binding) {
    return pressed.contains(binding);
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
    return look;
  }

  @Override
  public long tick() {
    return 0L;
  }
}
