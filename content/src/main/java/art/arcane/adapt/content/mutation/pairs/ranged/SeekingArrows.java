package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.SeekTrail;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Arrows steered toward a chosen creature a little each tick, the way Heartseeker turns its arrows: the fired arrow
 * itself turns and faces along its flight. The owning ability ticks every 50 ms while {@link #isEmpty()} is false and
 * calls {@link #steer()}. An arrow Trueflight flies is Trueflight's alone and is let go.
 */
final class SeekingArrows {
  private static final int LIMIT = 64;
  private final Map<UUID, Seek> seeking = new ConcurrentHashMap<>();

  /**
   * Steers {@code arrow} toward {@code target} by up to {@code turnRadians} a tick for {@code ticks}, within
   * {@code range}, drawn as {@code owner}'s seek trail.
   */
  void track(ProjectileRef arrow, LivingRef target, double turnRadians, int ticks, double range, ContentComponent owner) {
    track(arrow, target, turnRadians, ticks, range, owner, null);
  }

  /**
   * As {@link #track(ProjectileRef, LivingRef, double, int, double, ContentComponent)}; where no client draws the seek
   * trail, {@code accent} marks the arrow's path.
   */
  void track(ProjectileRef arrow, LivingRef target, double turnRadians, int ticks, double range,
             ContentComponent owner, @Nullable ParticleSpec accent) {
    track(arrow, target, turnRadians, ticks, range, owner, accent, null);
  }

  /** As {@link #track(ProjectileRef, LivingRef, double, int, double, ContentComponent, ParticleSpec)}, the streak in {@code colors}. */
  void track(ProjectileRef arrow, LivingRef target, double turnRadians, int ticks, double range,
             ContentComponent owner, @Nullable ParticleSpec accent, @Nullable SeekTrail.Colors colors) {
    if (seeking.size() < LIMIT) {
      seeking.put(arrow.uuid(), new Seek(arrow, target, turnRadians, AdaptApi.clock().tick() + ticks, range * range,
          arrow.velocity().length(), owner, accent, colors));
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
    Trueflight trueflight = PairAbility.owned(Trueflight.ID, Trueflight.class);
    Iterator<Seek> it = seeking.values().iterator();
    while (it.hasNext()) {
      Seek seek = it.next();
      if (now > seek.untilTick() || !seek.arrow().isValid() || seek.arrow().isInBlock() || !seek.target().isValid()
          || seek.target().isDead() || (trueflight != null && trueflight.steers(seek.arrow()))) {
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
    if (HeartseekerGuidance.struck(speed, seek.launchSpeed())) {
      seeking.remove(arrow.uuid());
      return;
    }
    if (speed < 1.0E-3D || aim.lengthSquared() < 1.0E-6D) {
      return;
    }
    HeartseekerGuidance.fly(arrow, turn(velocity.normalize(), aim.normalize(), seek.turnRadians()), speed);
    HeartseekerGuidance.trail(seek.owner(), arrow, seek.accent(), seek.colors());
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

  private record Seek(ProjectileRef arrow, LivingRef target, double turnRadians, long untilTick, double rangeSquared,
                      double launchSpeed, ContentComponent owner, @Nullable ParticleSpec accent,
                      @Nullable SeekTrail.Colors colors) {
  }
}
