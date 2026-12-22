package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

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
  private @Nullable HoldImpact impact;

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

  /**
   * Follows {@code body} in flight and bends its horizontal heading toward the point {@code target} gives each tick, by
   * at most {@code turnRate} radians, keeping its speed and its fall. Stops at a wall, when the point is gone for good,
   * after {@code maxTicks}, or when {@code watcher} says so; the watcher still sees every tick.
   */
  static void home(LivingRef body, Supplier<@Nullable Loc> target, double turnRate, int maxTicks, Watcher watcher) {
    follow(body, maxTicks, (Flight flight) -> {
      Loc point = target.get();
      if (point != null && flight.wall() == null) {
        flight.bend(point, turnRate);
      }
      return watcher.tick(flight) || flight.wall() != null;
    });
  }

  private void bend(Loc point, double turnRate) {
    Vec3 now = target.velocity();
    double speed = Math.hypot(now.x(), now.z());
    Loc at = target.location();
    double dx = point.x() - at.x();
    double dz = point.z() - at.z();
    if (speed < 1.0E-3D || (dx * dx) + (dz * dz) < 1.0E-6D) {
      return;
    }
    double heading = Math.atan2(now.z(), now.x());
    double wanted = Math.atan2(dz, dx);
    double delta = Math.atan2(Math.sin(wanted - heading), Math.cos(wanted - heading));
    double turned = heading + Math.max(-turnRate, Math.min(turnRate, delta));
    target.setVelocity(new Vec3(Math.cos(turned) * speed, now.y(), Math.sin(turned) * speed));
    velocity = target.velocity();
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
    HoldImpact struck = UnarmedHolds.takeImpact(target.uuid());
    if (struck != null) {
      impact = struck;
    }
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

  /** Its velocity the tick before, the travel that led into a collision. */
  Vec3 previous() {
    return previous;
  }

  /** It left the ground and is back on it; where holds exist, the thrown creature's own impact says so. */
  boolean landed() {
    if (HoldPort.current().available()) {
      return impact != null && impact.struck() == null;
    }
    return airborne && target.isOnGround();
  }

  /** Where it struck, from a real hold's impact; null before one or where holds do not exist. */
  @Nullable HoldImpact impact() {
    return impact;
  }

  /** It is in the air and stopped rising this tick: the top of its arc. */
  boolean apex() {
    return airborne && !target.isOnGround() && previous.y() > 0D && velocity.y() <= 0D;
  }

  /** The solid block just ahead of it along its last horizontal travel, at its feet or head; null when clear. */
  @Nullable BlockRef wall() {
    if (impact != null && impact.struck() == null) {
      Vec3 into = new Vec3(previous.x(), 0D, previous.z());
      Loc at = into.lengthSquared() < MOVING_SQUARED ? impact.at() : impact.at().add(into.normalize().multiply(0.5D));
      BlockRef hit = at.world().blockAt(at.add(0D, 0.1D, 0D));
      return hit.isSolid() ? hit : null;
    }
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
