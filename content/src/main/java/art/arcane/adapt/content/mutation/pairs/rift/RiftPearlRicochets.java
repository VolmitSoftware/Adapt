package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.ProjectileCooperativeKeys;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Extra bounces for thrown pearls and potions. A bounce cancels the block hit, removes the projectile and throws a copy
 * back off the struck face that keeps its data, item and thrower. Each ability counts its bounces in a cooperative key.
 */
public final class RiftPearlRicochets {
  public static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  /** Pearl Rebound's and Phase Step's own bounce marks; a pearl carrying them is still a plain pearl. */
  private static final Id REBOUND_LEVEL = Id.adapt("rift_pearl_rebound_level");
  private static final Id REBOUNDED = Id.adapt("rift_pearl_rebounded");
  private static final double NUDGE = 0.3D;
  private static final double MIN_SPEED = 0.4D;

  private RiftPearlRicochets() {
  }

  /** A bounce counter stored on the projectile, cooperative so other projectile features still claim it. */
  public static DataKey<Integer> counter(String name) {
    DataKey<Integer> key = DataKey.adapt(name, DataCodecs.INT);
    ProjectileCooperativeKeys.register(key.id());
    return key;
  }

  /** The thrower of a plain ender pearl that hit a block and is still in the world, or null. */
  public static @Nullable PlayerRef pearlThrower(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!pearl.isValid() || e.hitBlock() == null || e.hitFace() == null || !ENDER_PEARL.equals(pearl.type())
        || !(pearl.shooter() instanceof PlayerRef player)) {
      return null;
    }
    return ProjectileCooperativeKeys.isUnclaimed(pearl.data(), REBOUND_LEVEL, REBOUNDED) ? player : null;
  }

  /** Bounces already counted under {@code key}. */
  public static int bounces(DataHolder data, DataKey<Integer> key) {
    Integer value = data.get(key);
    return value == null ? 0 : value;
  }

  /** {@code velocity} mirrored off {@code face}, at the same speed but never slower than a lazy toss. */
  public static Vec3 reflect(Vec3 velocity, BlockFace face) {
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    Vec3 incoming = velocity.lengthSquared() <= 1.0E-6D ? normal.multiply(-MIN_SPEED) : velocity;
    Vec3 reflected = incoming.subtract(normal.multiply(2D * incoming.dot(normal)));
    return reflected.normalize().multiply(Math.max(MIN_SPEED, incoming.length()));
  }

  /**
   * Cancels the hit and throws a copy of the projectile from {@code from} at {@code velocity}, one bounce more under
   * {@code key}. The struck projectile is removed, so its own landing never happens. Returns the copy, or null when
   * the projectile cannot be copied and the hit is left alone.
   */
  public static @Nullable ProjectileRef rebound(ProjectileHitEvent e, PlayerRef thrower, Loc from, Vec3 velocity,
                                                DataKey<Integer> key) {
    ProjectileRef projectile = e.projectile();
    ProjectileSnapshot snapshot = projectile.snapshot();
    if (snapshot == null) {
      return null;
    }
    int bounced = bounces(projectile.data(), key) + 1;
    e.setCancelled(true);
    projectile.remove();
    return snapshot.spawn(from, velocity, thrower, (ProjectileRef copy) -> {
      copy.data().set(key, bounced);
      RangedProjectiles.markCopy(copy);
    });
  }

  /**
   * Where a cancelled hit lets the projectile fly on (mod servers), bounces the struck projectile itself: the hit is
   * cancelled, it moves to {@code from} and leaves at {@code velocity}, one bounce more under {@code key}, so viewers
   * keep the same entity with its spin and tint. False elsewhere, and the caller uses {@link #rebound}.
   */
  public static boolean reboundInPlace(ProjectileHitEvent e, Loc from, Vec3 velocity, DataKey<Integer> key) {
    ProjectileRef projectile = e.projectile();
    if (!BoltPort.current().available() || !projectile.isValid()) {
      return false;
    }
    int bounced = bounces(projectile.data(), key) + 1;
    e.setCancelled(true);
    projectile.data().set(key, bounced);
    projectile.teleport(from.withRotation(projectile.location().yaw(), projectile.location().pitch()),
        TeleportCause.PLUGIN);
    projectile.setVelocity(velocity);
    return true;
  }

  /** Just off the face the projectile hit, where a bounced copy starts. */
  public static Loc offFace(ProjectileRef projectile, BlockFace face) {
    return projectile.location().add(face.dx() * NUDGE, face.dy() * NUDGE, face.dz() * NUDGE);
  }

  /** {@code at} moved onto the plane of {@code block}'s {@code face} and kept inside that face: where a throw struck it. */
  public static Loc facePoint(Loc at, BlockRef block, BlockFace face) {
    double x = face.dx() != 0 ? block.x() + (face.dx() > 0 ? 1D : 0D) : withinBlock(at.x(), block.x());
    double y = face.dy() != 0 ? block.y() + (face.dy() > 0 ? 1D : 0D) : withinBlock(at.y(), block.y());
    double z = face.dz() != 0 ? block.z() + (face.dz() > 0 ? 1D : 0D) : withinBlock(at.z(), block.z());
    return new Loc(at.world(), x, y, z, at.yaw(), at.pitch());
  }

  private static double withinBlock(double value, int low) {
    return Math.max(low, Math.min(low + 1D, value));
  }

  /** Whether a projectile that hit {@code block} on {@code face} is sitting in lava. */
  public static boolean inLava(ProjectileRef projectile, BlockRef block, BlockFace face) {
    return projectile.isInLava() || isLava(projectile.world().blockAt(projectile.location()))
        || isLava(block.relative(face));
  }

  public static boolean isLava(BlockRef block) {
    return block.type().equals(Id.minecraft("lava"));
  }
}
