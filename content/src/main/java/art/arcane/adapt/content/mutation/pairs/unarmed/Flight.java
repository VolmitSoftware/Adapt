package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Follows a thrown creature tick by tick on its own thread, telling a watcher where it is in its flight. */
final class Flight implements Runnable {
  private static final double MOVING_SQUARED = 0.01D;

  /** Called each tick of the flight; return true to stop following. */
  @FunctionalInterface
  interface Watcher {
    boolean tick(Flight flight);
  }

  final LivingRef target;
  private final int maxTicks;
  private final Watcher watcher;
  private @Nullable TaskHandle handle;
  private int ticks;
  private boolean airborne;
  private Vec3 velocity = Vec3.ZERO;
  private Vec3 previous = Vec3.ZERO;

  private Flight(LivingRef target, int maxTicks, Watcher watcher) {
    this.target = target;
    this.maxTicks = maxTicks;
    this.watcher = watcher;
  }

  /** Starts following {@code target} on the next tick for at most {@code maxTicks}. */
  static void follow(LivingRef target, int maxTicks, Watcher watcher) {
    Flight flight = new Flight(target, maxTicks, watcher);
    flight.handle = AdaptApi.scheduler().repeatEntity(target, flight, 1L, 1L, null);
  }

  @Override
  public void run() {
    ticks++;
    if (!target.isValid() || target.isDead() || ticks > maxTicks) {
      stop();
      return;
    }
    previous = velocity;
    velocity = target.velocity();
    if (!target.isOnGround()) {
      airborne = true;
    }
    if (watcher.tick(this)) {
      stop();
    }
  }

  void stop() {
    if (handle != null) {
      handle.cancel();
    }
  }

  int ticks() {
    return ticks;
  }

  Vec3 velocity() {
    return velocity;
  }

  /** It left the ground and is back on it. */
  boolean landed() {
    return airborne && target.isOnGround();
  }

  /** It is in the air and stopped rising this tick: the top of its arc. */
  boolean apex() {
    return airborne && !target.isOnGround() && previous.y() > 0D && velocity.y() <= 0D;
  }

  /** The solid block just ahead of it along its last horizontal travel, at its feet or head; null when clear. */
  @Nullable BlockRef wall() {
    Vec3 travel = new Vec3(previous.x(), 0D, previous.z());
    if (travel.lengthSquared() < MOVING_SQUARED) {
      travel = new Vec3(velocity.x(), 0D, velocity.z());
    }
    if (travel.lengthSquared() < MOVING_SQUARED) {
      return null;
    }
    Vec3 step = travel.normalize().multiply((target.width() / 2D) + 0.6D);
    Loc at = target.location();
    for (int height = 0; height <= 1; height++) {
      BlockRef block = at.world().blockAt(at.add(step.x(), height + 0.1D, step.z()));
      if (block.isSolid()) {
        return block;
      }
    }
    return null;
  }
}
