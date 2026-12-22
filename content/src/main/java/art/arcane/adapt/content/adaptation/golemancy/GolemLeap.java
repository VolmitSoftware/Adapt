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
    Vec3 launch = launch(body.location(), to, apex);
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
        landed.accept(golem);
      }
    };
    watch(golem, body, ticks, finish);
    return true;
  }

  /** The launch velocity for a drag-free arc from {@code from} to {@code to} peaking {@code apex} above the higher end. */
  static Vec3 launch(Loc from, Loc to, double apex) {
    double rise = Math.max(0.5D, apex) + Math.max(0D, to.y() - from.y());
    double fall = rise - (to.y() - from.y());
    double up = Math.sqrt(2D * GRAVITY * rise);
    double airTicks = up / GRAVITY + Math.sqrt(2D * Math.max(0D, fall) / GRAVITY);
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    return new Vec3(dx / airTicks, up, dz / airTicks);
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
