package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.content.golem.GolemActing;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * The blow that lands a golem's work, seen on every client: a bone golem swings its arm, an iron golem's two-armed
 * swing comes down (started by its wind-up, or now when the work came without one), a frost golem hops at the job while
 * its wind-up's lean carries its head forward.
 * Each job supplies its own impact at the target.
 */
public final class GolemWorkMotion {
  private static final int FACE_TICKS = 4;
  private static final double HOP = 0.28D;
  private static final double LUNGE = 0.12D;
  private static final double WALK_SPEED = 1.0D;

  private GolemWorkMotion() {
  }

  /**
   * Paths a bound golem toward {@code target} so it stands within {@code reach} of the cell's center. True when it is already
   * there or a path was found; the golem's brain may repath it unless its navigation is held.
   */
  public static boolean walkTo(GolemHandle golem, BlockRef target, double reach) {
    MobRef body = golem.entity();
    if (golem.isRetired() || golem.isDormant() || body == null || !body.isValid() || target == null) {
      return false;
    }
    Loc center = target.location().add(0.5D, 0.5D, 0.5D);
    Loc here = body.location();
    if (!here.sameWorld(center)) {
      return false;
    }
    if (here.distanceSquared(center) <= reach * reach) {
      return true;
    }
    return body.pathTo(target.location().add(0.5D, 0D, 0.5D), WALK_SPEED);
  }

  /** The golem's work blow at {@code at}: it turns to face it and swings, or a frost golem hops at it. */
  public static void swing(MobRef body, Loc at) {
    GolemBody kind = GolemBody.of(body).orElse(GolemBody.BONE);
    if (kind == GolemBody.FROST) {
      hop(body, at.position().subtract(body.location().position()));
      return;
    }
    blow(body, kind, at);
  }

  /**
   * The same blow for an ability timed to a hit at {@code at}: every golem turns to face it and swings, and a frost
   * golem only turns, so no golem is moved.
   */
  public static void pose(MobRef body, Loc at) {
    GolemBody kind = GolemBody.of(body).orElse(GolemBody.BONE);
    if (kind == GolemBody.FROST) {
      GolemActing.face(body, at, FACE_TICKS);
      return;
    }
    blow(body, kind, at);
  }

  private static void blow(MobRef body, GolemBody kind, Loc at) {
    GolemActing.face(body, at, FACE_TICKS);
    if (kind == GolemBody.IRON) {
      if (!GolemActing.wound(body)) {
        AccentPort.current().play(body, AccentPort.Accent.ARMS_RAISED);
      }
      return;
    }
    body.swingHand(Hand.MAIN_HAND);
  }

  private static void hop(MobRef body, Vec3 toward) {
    if (!body.isOnGround()) {
      return;
    }
    Vec3 flat = new Vec3(toward.x(), 0D, toward.z());
    Vec3 lunge = flat.length() < 1.0E-3D ? Vec3.ZERO : flat.normalize().multiply(LUNGE);
    Vec3 now = body.velocity();
    body.setVelocity(new Vec3(lunge.x(), Math.max(now.y(), HOP), lunge.z()));
  }
}
