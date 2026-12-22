package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/** Heartseeker's lock-on and flight, for anything that aims an arrow at a locked target. */
public final class HeartseekerGuidance {
  private static final double HOMING_LUNGE_RADIUS = 1.5D;

  private HeartseekerGuidance() {
  }

  /**
   * The living entity the player is looking at within {@code range}, if the whole ray is in loaded, owned chunks. When
   * nothing is in plain sight, a creature behind walls that a {@link Trueflight#treatVisible} rule lets the player see.
   */
  public static LivingRef lockCandidate(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 direction = eye.direction();
    if (!rayPathOwned(eye, direction, range)) {
      return null;
    }
    RayHit hit = player.world().rayTrace(
        eye.position(),
        direction,
        range,
        false,
        0.6D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid())
            && !entity.has(EntityTrait.ARMOR_STAND)
    );
    if (hit != null && hit.entity() instanceof LivingRef target) {
      return target;
    }
    if (!Trueflight.anyTreatedVisible()) {
      return null;
    }
    RayHit behindWall = player.world().rayTraceEntityHit(eye.position(), direction, range, 0.6D,
        (EntityRef entity) -> entity instanceof LivingRef living && !entity.uuid().equals(player.uuid())
            && Trueflight.seenThroughWalls(player, living));
    return behindWall != null && behindWall.entity() instanceof LivingRef found ? found : null;
  }

  public static boolean rayPathOwned(Loc origin, Vec3 direction, double distance) {
    WorldRef world = origin.world();
    Vec3 unit = direction.lengthSquared() <= 0.000001D
        ? Vec3.ZERO
        : direction.normalize();
    double length = Math.max(0D, distance);
    double endX = origin.x() + (unit.x() * length);
    double endZ = origin.z() + (unit.z() * length);
    boolean regionized = AdaptApi.scheduler().isRegionized();
    return HeartseekerChunkTraversal.allChunks(
        origin.x(),
        origin.z(),
        endX,
        endZ,
        (chunkX, chunkZ) -> world.isChunkLoaded(chunkX, chunkZ)
            && (!regionized || AdaptApi.scheduler().owns(world, chunkX, chunkZ))
    );
  }

  /** The steady speed a seeking arrow keeps, from its launch speed. */
  public static double seekSpeed(ProjectileRef arrow) {
    return HeartseekerFlightMath.seekSpeed(arrow.velocity().length());
  }

  public static void fly(ProjectileRef arrow, Vec3 direction, double speed) {
    Vec3 normalized = direction.lengthSquared() <= 0.000001D
        ? new Vec3(0D, 0D, 1D)
        : direction.normalize();
    HeartseekerFlightMath.Facing facing = HeartseekerFlightMath.facing(normalized);
    arrow.setRotation(facing.yaw(), facing.pitch());
    arrow.setVelocity(normalized.multiply(speed));
  }

  /** As {@link #trail(ContentComponent, ProjectileRef, ParticleSpec, SeekTrail.Colors)} in the default streak. */
  public static void trail(ContentComponent owner, ProjectileRef arrow, @Nullable ParticleSpec accent) {
    trail(owner, arrow, accent, null);
  }

  /**
   * Keeps {@code owner}'s {@link SeekTrail} on the arrow in {@code colors} for every client that draws it, and draws
   * {@code accent} once where the arrow flies for every nearby client that does not. A null accent draws nothing.
   */
  public static void trail(ContentComponent owner, ProjectileRef arrow, @Nullable ParticleSpec accent,
                           @Nullable SeekTrail.Colors colors) {
    SeekTrail.hold(owner, arrow, colors);
    if (accent == null) {
      return;
    }
    PlayerRef shooter = arrow.shooter() instanceof PlayerRef player ? player : null;
    RangedFidelity.plain(owner, arrow.location(), FxPriority.TRAIL, FxKind.AESTHETIC, shooter,
        (FxEmitter plain) -> plain.particle(accent, 1, 0D, 0D, 0D, 0D, 0D));
  }

  /**
   * Bends the fired arrow itself toward the middle of {@code target} by up to {@code degreesPerTick} a tick for
   * {@code ticks}, flying at {@code speed}, facing along its flight and drawn as {@code owner}'s {@link SeekTrail}. It
   * stops once the arrow strikes or lands, or either one is gone.
   */
  public static void home(ContentComponent owner, ProjectileRef arrow, EntityRef target, double degreesPerTick,
                          int ticks, double speed) {
    if (ticks > 0) {
      AdaptApi.scheduler().runEntity(arrow, () -> homeStep(owner, arrow, target, degreesPerTick, ticks, speed), 1L);
    }
  }

  private static void homeStep(ContentComponent owner, ProjectileRef arrow, EntityRef target, double degreesPerTick,
                               int ticks, double speed) {
    if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock() || arrow.isOnGround() || !target.isValid()
        || target.isDead() || !target.world().uid().equals(arrow.world().uid())
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target))) {
      return;
    }
    Vec3 velocity = arrow.velocity();
    if (struck(velocity.length(), speed)) {
      return;
    }
    Vec3 toTarget = target.location().add(0D, target.height() * 0.5D, 0D).position()
        .subtract(arrow.location().position());
    double distance = toTarget.length();
    if (distance > 0.000001D) {
      Vec3 current = velocity.lengthSquared() <= 0.000001D ? toTarget : velocity;
      double turnDegrees = HeartseekerFlightMath.pursuitTurnDegrees(degreesPerTick, speed, distance,
          HOMING_LUNGE_RADIUS);
      fly(arrow, HeartseekerFlightMath.turnTowards(current, toTarget, Math.toRadians(turnDegrees)), speed);
    }
    SeekTrail.hold(owner, arrow);
    home(owner, arrow, target, degreesPerTick, ticks - 1, speed);
  }

  /**
   * Whether a steered projectile has struck something: it lost most of its speed, as a trident does when it hits and
   * falls back before Loyalty carries it home. Steering it any further would fight that return.
   */
  public static boolean struck(double speed, double steeredSpeed) {
    return steeredSpeed > 0.000001D && speed < steeredSpeed * 0.3D;
  }

  /**
   * One tick of seeking flight from {@code position} toward {@code target}: an opening arc that bends from the launch
   * direction, then a direct chase that turns harder once inside the lunge radius.
   */
  public static Turn steer(Arc arc, Vec3 direction, Vec3 position, Vec3 target, Vec3 arcOrigin, Vec3 arcDirection,
                           double traveled, boolean arcActive) {
    Vec3 toTarget = target.subtract(position);
    double distance = toTarget.length();
    if (distance <= 0.000001D) {
      return new Turn(direction, arcActive);
    }

    boolean active = HeartseekerFlightMath.initialArcContinues(arcActive, traveled, arc.initialArcDistance(), distance,
        arc.lungeRadius());
    Vec3 desired = active
        ? HeartseekerFlightMath.quadraticArcGuidance(arcOrigin, arcDirection, target, traveled,
            arc.initialArcControlDistance(), arc.initialArcDistance())
        : toTarget.multiply(1D / distance);
    double turnDegrees = !active && distance <= arc.lungeRadius()
        ? arc.lungeTurnDegreesPerTick()
        : arc.turnDegreesPerTick();
    return new Turn(HeartseekerFlightMath.turnTowards(direction, desired, Math.toRadians(turnDegrees)), active);
  }

  /**
   * One tick of a seeking arrow's chase from {@code position} toward {@code target}, shared by the flight and its
   * preview: the opening arc while it lasts, then a pursuit that turns tight enough to close on a near mark, looping
   * over the top when {@code loopingBack} returns it to the mob it just passed through.
   */
  public static Chase chase(Arc arc, Vec3 velocity, Vec3 position, Vec3 target, Vec3 arcOrigin, Vec3 arcDirection,
                            double arcTraveled, boolean arcActive, boolean loopingBack, double speed,
                            double elapsedTicks) {
    Vec3 toTarget = target.subtract(position);
    double distance = toTarget.length();
    Vec3 current = velocity.lengthSquared() <= 0.000001D ? toTarget : velocity;
    if (distance <= 0.000001D) {
      Vec3 heading = current.lengthSquared() <= 0.000001D ? new Vec3(0D, 0D, 1D) : current.normalize();
      return new Chase(heading, heading, false, 0D);
    }
    boolean active = arcOrigin != null && arcDirection != null
        && HeartseekerFlightMath.initialArcContinues(arcActive, arcTraveled, arc.initialArcDistance(), distance,
        arc.lungeRadius());
    Vec3 desired = active
        ? HeartseekerFlightMath.quadraticArcGuidance(arcOrigin, arcDirection, target, arcTraveled,
            arc.initialArcControlDistance(), arc.initialArcDistance())
        : toTarget.multiply(1D / distance);
    current = current.normalize();
    if (loopingBack && distance > arc.lungeRadius()) {
      desired = HeartseekerFlightMath.overTheTop(current, desired);
    }
    double turnDegrees = !active && (distance <= arc.lungeRadius() || loopingBack)
        ? arc.lungeTurnDegreesPerTick()
        : arc.turnDegreesPerTick();
    if (!active) {
      turnDegrees = HeartseekerFlightMath.pursuitTurnDegrees(turnDegrees, speed, distance, arc.lungeRadius());
    }
    Vec3 direction = HeartseekerFlightMath.turnTowards(current, desired, Math.toRadians(turnDegrees * elapsedTicks));
    return new Chase(direction, desired, active, distance);
  }

  /** A chase step: the new heading, the heading it turned toward, and whether the opening arc still runs. */
  public record Chase(Vec3 direction, Vec3 desired, boolean arcActive, double distance) {
  }

  public record Arc(double initialArcDistance, double initialArcControlDistance, double lungeRadius,
                    double turnDegreesPerTick, double lungeTurnDegreesPerTick) {
    public Arc {
      initialArcDistance = Math.max(2D, initialArcDistance);
      initialArcControlDistance = Math.max(1D, initialArcControlDistance);
      lungeRadius = Math.max(1D, lungeRadius);
      turnDegreesPerTick = Math.max(1D, Math.min(90D, turnDegreesPerTick));
      lungeTurnDegreesPerTick = Math.max(1D, Math.min(90D, lungeTurnDegreesPerTick));
    }

    static Arc of(RangedHeartseeker.Config config) {
      return new Arc(config.initialArcDistance, config.initialArcControlDistance, config.lungeRadius,
          config.turnDegreesPerTick, config.lungeTurnDegreesPerTick);
    }
  }

  public record Turn(Vec3 direction, boolean arcActive) {
  }
}
