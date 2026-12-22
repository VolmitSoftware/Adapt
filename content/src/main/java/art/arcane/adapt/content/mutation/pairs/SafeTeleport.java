package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Moves an entity for an ability only to a spot the acting player may send it to. Players go through
 * {@link RiftBlink#admitPredicted}; everything else stays in its world, inside the border at both ends, passes the
 * owner's region and interaction checks and lands with room to stand. Call on the entity's region thread.
 */
public final class SafeTeleport {
  private SafeTeleport() {
  }

  /**
   * Checks a fixed endpoint before changing the world or launching the player toward it. A redirect cannot
   * substitute a different location for a particular elevator, lava bank or room about to be dug.
   */
  public static boolean allowsFixed(Adaptation<?> owner, PlayerRef player, Loc endpoint) {
    if (!player.isOnline() || player.isDead() || !player.location().sameWorld(endpoint)
        || !AdaptApi.scheduler().owns(endpoint) || !endpoint.world().isChunkLoaded(endpoint.blockX() >> 4, endpoint.blockZ() >> 4)) {
      return false;
    }
    Loc granted = RiftBlink.admitPredicted(owner, player, player.location(), endpoint);
    return granted != null && granted.distanceSquared(endpoint) < 1.0E-8D;
  }

  /** Rechecks a previously admitted endpoint after a delay, without announcing a second teleport. */
  public static boolean ready(Adaptation<?> owner, PlayerRef player, Loc endpoint) {
    return player.isOnline() && !player.isDead() && player.location().sameWorld(endpoint)
        && RiftBlinkPath.isSafeDestination(endpoint, player.height())
        && owner.canInteract(player, endpoint) && owner.checkRegion(player, endpoint);
  }

  /** Whether {@link #moveEntity} would move {@code entity} to {@code to}; nothing is moved. */
  public static boolean admits(Adaptation<?> owner, PlayerRef player, EntityRef entity, Loc to) {
    return admitted(owner, player, entity, to) != null;
  }

  /**
   * Moves {@code entity} to {@code to} when {@link #admits} allows it. A moved creature or projectile arrives with no
   * velocity and no fall distance; a player keeps both. False moves nothing.
   */
  public static boolean moveEntity(Adaptation<?> owner, PlayerRef player, EntityRef entity, Loc to) {
    Loc spot = admitted(owner, player, entity, to);
    if (spot == null) {
      return false;
    }
    if (entity instanceof PlayerRef) {
      entity.teleport(spot, TeleportCause.PLUGIN);
      return true;
    }
    entity.setVelocity(Vec3.ZERO);
    entity.setFallDistance(0F);
    CompletableFuture<Boolean> moved = entity.teleport(spot, TeleportCause.PLUGIN);
    moved.thenAccept((Boolean done) -> {
      if (Boolean.TRUE.equals(done)) {
        AdaptApi.scheduler().runEntity(entity, () -> settle(entity));
      }
    });
    return true;
  }

  private static void settle(EntityRef entity) {
    entity.setVelocity(Vec3.ZERO);
    entity.setFallDistance(0F);
  }

  private static @Nullable Loc admitted(Adaptation<?> owner, PlayerRef player, EntityRef entity, Loc to) {
    if (entity.isDead() || !entity.isValid()) {
      return null;
    }
    Loc from = entity.location();
    if (entity instanceof PlayerRef moved) {
      if (!moved.uuid().equals(player.uuid()) && !ownerMayMove(owner, player, entity, from, to)) {
        return null;
      }
      Loc spot = RiftBlink.admitPredicted(owner, moved, from, to);
      return spot != null && spot.sameWorld(to) ? spot : null;
    }
    if (!from.sameWorld(to) || !inside(from) || !inside(to) || !ownerMayMove(owner, player, entity, from, to)
        || !RiftBlinkPath.isSafeDestination(to, entity.height())) {
      return null;
    }
    if (entity instanceof LivingRef living && !TargetRules.movable(player, living)) {
      return null;
    }
    return to;
  }

  private static boolean ownerMayMove(Adaptation<?> owner, PlayerRef player, EntityRef entity, Loc from, Loc to) {
    return owner.allows(ProtectionCheck.REGION, player, to, entity)
        && owner.allows(ProtectionCheck.INTERACT, player, from, entity);
  }

  private static boolean inside(Loc at) {
    return at.world().isInsideBorder(at.position());
  }
}
