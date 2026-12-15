package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.content.golem.GolemActing;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The blow that lands a golem's work, seen on every client: a bone golem swings its arm, an iron golem's two-armed
 * swing comes down (started by its wind-up, or now when the work came without one), a frost golem hops at the job while
 * its wind-up's lean carries its head forward.
 * Each job supplies its own impact at the target.
 */
final class GolemWorkMotion {
  private static final int FACE_TICKS = 4;
  private static final double HOP = 0.28D;
  private static final double LUNGE = 0.12D;

  private GolemWorkMotion() {
  }

  static void swing(GolemContext golem, Loc at) {
    MobRef body = golem.golem();
    Vec3 toward = at.position().subtract(body.location().position());
    GolemBody kind = GolemBody.of(body).orElse(GolemBody.BONE);
    if (kind != GolemBody.FROST) {
      GolemActing.face(body, at, FACE_TICKS);
    }
    switch (kind) {
      case IRON -> {
        if (!GolemActing.wound(body)) {
          AccentPort.current().play(body, AccentPort.Accent.ARMS_RAISED);
        }
      }
      case FROST -> hop(body, toward);
      case BONE, COPPER -> body.swingHand(Hand.MAIN_HAND);
    }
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
