package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Arrows steered toward a chosen creature a little each tick, the way Heartseeker turns its arrows. The owning ability
 * ticks every 50 ms while {@link #isEmpty()} is false and calls {@link #steer()}. Where bolts exist the arrow becomes
 * one that homes by itself on both sides, and nothing is left to steer here.
 */
final class SeekingArrows {
  private static final int LIMIT = 64;
  private final Map<UUID, Seek> seeking = new ConcurrentHashMap<>();

  /** Steers {@code arrow} toward {@code target} by up to {@code turnRadians} a tick for {@code ticks}, within {@code range}. */
  void track(ProjectileRef arrow, LivingRef target, double turnRadians, int ticks, double range) {
    track(arrow, target, turnRadians, ticks, range, null);
  }

  /** As {@link #track(ProjectileRef, LivingRef, double, int, double)}; a bolt draws {@code trail} behind it. */
  void track(ProjectileRef arrow, LivingRef target, double turnRadians, int ticks, double range, @Nullable Id trail) {
    BoltSpec.Builder spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .damage(arrow.damage())
        .pierce(arrow.pierceLevel())
        .lifetimeTicks(Math.max(ticks, 200));
    if (trail != null) {
      spec.trail(trail);
    }
    if (RangedFidelity.seek(arrow, target, spec.build(), Math.toDegrees(turnRadians)).isPresent()) {
      return;
    }
    if (seeking.size() < LIMIT) {
      seeking.put(arrow.uuid(), new Seek(arrow, target, turnRadians, AdaptApi.clock().tick() + ticks, range * range));
    }
  }

  boolean isEmpty() {
    return seeking.isEmpty();
  }

  boolean tracks(ProjectileRef arrow) {
    return seeking.containsKey(arrow.uuid());
  }

  void steer() {
    long now = AdaptApi.clock().tick();
    Iterator<Seek> it = seeking.values().iterator();
    while (it.hasNext()) {
      Seek seek = it.next();
      if (now > seek.untilTick() || !seek.arrow().isValid() || seek.arrow().isInBlock() || !seek.target().isValid()
          || seek.target().isDead()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(seek.arrow(), () -> turn(seek));
    }
  }

  private void turn(Seek seek) {
    ProjectileRef arrow = seek.arrow();
    Vec3 aim = seek.target().location().add(0D, seek.target().height() * 0.5D, 0D).position()
        .subtract(arrow.location().position());
    if (!arrow.world().uid().equals(seek.target().world().uid()) || aim.lengthSquared() > seek.rangeSquared()) {
      seeking.remove(arrow.uuid());
      return;
    }
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    if (speed < 1.0E-3D || aim.lengthSquared() < 1.0E-6D) {
      return;
    }
    arrow.setVelocity(turn(velocity.normalize(), aim.normalize(), seek.turnRadians()).multiply(speed));
  }

  /** {@code from} turned toward {@code to} by at most {@code maxRadians}; both are unit vectors. */
  static Vec3 turn(Vec3 from, Vec3 to, double maxRadians) {
    double cos = Math.max(-1D, Math.min(1D, from.dot(to)));
    double angle = Math.acos(cos);
    if (angle <= maxRadians || angle < 1.0E-6D) {
      return to;
    }
    Vec3 blended = from.add(to.subtract(from).multiply(maxRadians / angle));
    return blended.lengthSquared() < 1.0E-9D ? to : blended.normalize();
  }

  private record Seek(ProjectileRef arrow, LivingRef target, double turnRadians, long untilTick, double rangeSquared) {
  }
}
