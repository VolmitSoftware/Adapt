package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** A physical jump for a bound golem: one launch velocity, never a teleport. */
public final class GolemLeap {
  private static final double GRAVITY = 0.08D;
  /** What vanilla leaves of an airborne body's fall and of its glide after each tick. */
  private static final double FALL_DRAG = 0.98D;
  private static final double GLIDE_DRAG = 0.91D;
  private static final double LIFT_STEP = 1.005D;
  private static final int MIN_AIR_TICKS = 3;
  private static final int TIMEOUT_TICKS = 80;

  private GolemLeap() {
  }

  /**
   * Launches the golem on an arc that peaks {@code apex} blocks above the higher of its feet and {@code to}, and calls
   * {@code landed} once it touches ground or after a timeout. The brain stops pathing while it flies. Runs on the golem's
   * thread; false when the golem cannot leap now.
   */
  public static boolean leap(GolemHandle golem, Loc to, double apex, Consumer<GolemHandle> landed) {
    MobRef body = golem.entity();
    if (golem.isRetired() || golem.isDormant() || body == null || !body.isValid() || to == null || !body.location().sameWorld(to)) {
      return false;
    }
    Vec3 launch = launch(body.location(), to, apex, friction(body));
    Optional<GolemBrain> brain = GolemancyRuntime.brain(body);
    brain.ifPresent((GolemBrain held) -> held.holdNavigation(true));
    body.setFallDistance(0F);
    body.setVelocity(launch);
    AtomicInteger ticks = new AtomicInteger();
    AtomicBoolean done = new AtomicBoolean();
    Runnable finish = () -> {
      if (done.compareAndSet(false, true)) {
        brain.ifPresent((GolemBrain held) -> held.holdNavigation(false));
        body.setFallDistance(0F);
        if (body.isValid() && body.isOnGround()) {
          body.setVelocity(new Vec3(0D, body.velocity().y(), 0D));
        }
        landed.accept(golem);
      }
    };
    watch(golem, body, ticks, finish);
    return true;
  }

  /** The friction of the ground the golem jumps off, which brakes it on the first tick; 1 in the air. */
  private static double friction(MobRef body) {
    if (!body.isOnGround()) {
      return 1D;
    }
    return AdaptApi.platform().host().items().blockFriction(body.world().blockAt(body.location().add(0D, -0.500001D, 0D)).type());
  }

  /**
   * The launch velocity that carries a body from {@code from} to {@code to} under vanilla gravity and drag, peaking at
   * least {@code apex} above the higher end.
   */
  static Vec3 launch(Loc from, Loc to, double apex, double friction) {
    double climb = to.y() - from.y();
    double rise = Math.max(0.5D, apex) + Math.max(0D, climb);
    double up = Math.sqrt(2D * GRAVITY * rise);
    while (peak(up) < rise) {
      up *= LIFT_STEP;
    }
    double glide = glide(up, climb, friction);
    return new Vec3((to.x() - from.x()) / glide, up, (to.z() - from.z()) / glide);
  }

  /** How high a body launched at {@code up} gets. */
  private static double peak(double up) {
    double height = 0D;
    for (double rising = up; rising > 0D; rising = (rising - GRAVITY) * FALL_DRAG) {
      height += rising;
    }
    return height;
  }

  /** Blocks a body travels for each block per tick of launch speed until it comes down to {@code climb}. */
  private static double glide(double up, double climb, double friction) {
    double height = up;
    double rising = (up - GRAVITY) * FALL_DRAG;
    double travelled = 1D;
    double share = friction * GLIDE_DRAG;
    while (rising > 0D || height > climb) {
      height += rising;
      travelled += share;
      rising = (rising - GRAVITY) * FALL_DRAG;
      share *= GLIDE_DRAG;
    }
    return travelled;
  }

  private static void watch(GolemHandle golem, MobRef body, AtomicInteger ticks, Runnable finish) {
    boolean queued = AdaptApi.scheduler().runEntity(body, () -> {
      int flown = ticks.incrementAndGet();
      if (golem.isRetired() || !body.isValid() || flown >= TIMEOUT_TICKS || (flown >= MIN_AIR_TICKS && body.isOnGround())) {
        finish.run();
        return;
      }
      watch(golem, body, ticks, finish);
    }, 1L, finish);
    if (!queued) {
      finish.run();
    }
  }
}
