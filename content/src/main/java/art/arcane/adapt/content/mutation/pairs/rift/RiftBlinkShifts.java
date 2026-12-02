package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Moves where a Rift Blink lands and what speed it leaves with, for the Rift pair abilities that change a blink. */
public final class RiftBlinkShifts {
  private RiftBlinkShifts() {
  }

  /**
   * A Rift Blink, or a Phase Step blink: a player who mutated Rift blinks only through Phase Step, which stands in for
   * Rift Blink.
   */
  public static boolean blinked(PlayerTeleportEvent e) {
    return RiftMoves.isBlink(e) || RiftMoves.isPhase(e);
  }

  /** Lands the blink at {@code destination}, facing as before, and keeps it known as the same kind of blink. */
  public static void redirect(PlayerTeleportEvent e, Loc destination) {
    boolean phase = RiftMoves.isPhase(e);
    Loc to = destination.withRotation(e.to().yaw(), e.to().pitch());
    e.setTo(to);
    if (phase) {
      RiftTeleports.phasing(e.player(), to);
    } else {
      RiftTeleports.blinking(e.player(), to);
    }
  }

  /**
   * The farthest safe spot up to {@code extra} blocks past the blink's landing along its line, in clear sight of the
   * landing, or null when there is none.
   */
  public static @Nullable Loc stretched(PlayerTeleportEvent e, double extra) {
    Loc from = RiftMoves.from(e);
    Loc to = e.to();
    if (!(extra >= 0.5D) || !from.sameWorld(to)) {
      return null;
    }
    Vec3 travel = to.position().subtract(from.position());
    if (travel.lengthSquared() < 0.0001D) {
      return null;
    }
    Vec3 direction = travel.normalize();
    PlayerRef player = e.player();
    double eye = player.eyeLocation().y() - player.location().y();
    Loc sight = to.add(0D, eye, 0D);
    for (double step = extra; step >= 0.5D; step -= 0.5D) {
      Loc candidate = to.add(direction.multiply(step));
      if (RiftBlinkPath.isSafeDestination(candidate, player.height())
          && RiftBlinkPath.hasClearSight(sight, candidate.add(0D, eye, 0D))) {
        return candidate;
      }
    }
    return null;
  }

  /** The level direction the blink travelled, or the player's level look when it went straight up or down. */
  public static Vec3 heading(PlayerTeleportEvent e) {
    Vec3 travel = e.to().position().subtract(RiftMoves.from(e).position()).withY(0D);
    if (travel.lengthSquared() > 0.0001D) {
      return travel.normalize();
    }
    Vec3 look = e.player().eyeLocation().direction().withY(0D);
    return look.lengthSquared() > 0.0001D ? look.normalize() : new Vec3(0D, 0D, 1D);
  }

  /** Sets the level speed one tick after the blink lands, once the blink's own arrival push is applied. */
  public static void carry(PlayerRef player, Vec3 level) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()) {
        player.setVelocity(new Vec3(level.x(), player.velocity().y(), level.z()));
      }
    }, 1L);
  }
}
