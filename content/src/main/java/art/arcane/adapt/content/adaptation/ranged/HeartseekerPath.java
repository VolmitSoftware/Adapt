package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The flight a locked Heartseeker shot will take: the curve to its mark, then each Piercing or Ricochet pass through
 * the mob and on to the next one, or round and back when it is alone. Steps tick by tick with the same chase, exit and
 * target rules as the arrow itself.
 */
public final class HeartseekerPath {
  private static final double HIT_MARGIN = 0.3D;
  private static final int MAX_TICKS = 640;

  private HeartseekerPath() {
  }

  /**
   * Predicts the flight from {@code start} launched along {@code launch} at the locked {@code first} mob, among
   * {@code marks}, the creatures it could chain to.
   */
  public static Path predict(Settings settings, Vec3 start, Vec3 launch, UUID first, List<Mark> marks) {
    List<Vec3> points = new ArrayList<>();
    List<Vec3> hits = new ArrayList<>();
    Mark target = find(marks, first);
    if (target == null || launch.lengthSquared() <= 0.000001D) {
      return new Path(points, hits);
    }

    HeartseekerGuidance.Arc arc = settings.arc();
    double speed = settings.speed();
    Vec3 position = start;
    Vec3 direction = launch.normalize();
    Vec3 arcOrigin = start;
    Vec3 arcDirection = direction;
    double arcTraveled = 0D;
    boolean arcActive = true;
    int passes = settings.passes();
    Set<UUID> struck = new HashSet<>();
    UUID previous = null;
    Vec3 exitDirection = null;
    Vec3 exitOrigin = null;
    double exitMinimum = 0D;
    int passTicks = 0;
    points.add(position);

    for (int tick = 0; tick < MAX_TICKS && passTicks < settings.maxTicksPerPass(); tick++, passTicks++) {
      Vec3 heading;
      if (exitDirection != null && position.distanceSquared(exitOrigin) < exitMinimum * exitMinimum) {
        heading = exitDirection;
      } else {
        exitDirection = null;
        HeartseekerGuidance.Chase chase = HeartseekerGuidance.chase(arc, direction, position, target.aim(),
            arcActive ? arcOrigin : null, arcActive ? arcDirection : null, arcTraveled, arcActive,
            target.id().equals(previous), speed, 1D);
        arcActive = chase.arcActive();
        heading = chase.direction();
      }

      Vec3 next = position.add(heading.multiply(speed));
      boolean exiting = exitDirection != null;
      Strike strike = firstStrike(marks, position, next, previous, target.id(), exiting);
      if (strike == null) {
        if (arcActive) {
          arcTraveled += speed;
        }
        position = next;
        direction = heading;
        points.add(position);
        continue;
      }

      points.add(strike.at());
      hits.add(strike.at());
      if (passes <= 0) {
        return new Path(points, hits);
      }
      passes--;
      Mark victim = strike.mark();
      struck.add(victim.id());
      exitDirection = RangedHeartseeker.resolveContinuationDirection(heading, Vec3.ZERO, heading);
      Vec3 impact = strike.at().distanceSquared(victim.feet()) > 4D ? victim.aim() : strike.at();
      exitOrigin = impact.add(exitDirection.multiply(
          RangedHeartseeker.continuationExitDistance(impact, victim.box(), exitDirection) + settings.exitOffset()));
      previous = victim.id();
      target = next(marks, victim, exitOrigin, settings.reseekRadius(), struck);
      exitMinimum = HeartseekerFlightMath.repeatExitDistance(speed, victim.maxNoDamageTicks(),
          arc.lungeTurnDegreesPerTick(), settings.exitDistance());
      if (!target.id().equals(victim.id())) {
        exitMinimum = Math.min(exitMinimum, HeartseekerChainRules.FRESH_TARGET_EXIT_DISTANCE);
      }
      position = exitOrigin;
      direction = exitDirection;
      arcActive = false;
      passTicks = 0;
      points.add(position);
    }
    return new Path(points, hits);
  }

  private static Mark next(List<Mark> marks, Mark victim, Vec3 center, double radius, Set<UUID> struck) {
    Box area = Box.around(center, radius, radius, radius);
    List<Mark> candidates = new ArrayList<>();
    candidates.add(victim);
    for (Mark mark : marks) {
      if (!mark.id().equals(victim.id()) && area.contains(mark.feet())) {
        candidates.add(mark);
      }
    }
    candidates.sort(Comparator.comparingInt((Mark mark) -> HeartseekerChainRules.preference(mark.id(), victim.id(), struck))
        .thenComparingDouble((Mark mark) -> mark.feet().distanceSquared(center)));
    return candidates.getFirst();
  }

  private static Strike firstStrike(List<Mark> marks, Vec3 from, Vec3 to, UUID previous, UUID target, boolean exiting) {
    Strike best = null;
    for (Mark mark : marks) {
      if (HeartseekerChainRules.passesThroughPreviousVictim(previous, target, mark.id(), exiting)) {
        continue;
      }
      double entry = entry(mark.box().expand(HIT_MARGIN), from, to);
      if (entry >= 0D && (best == null || entry < best.fraction())) {
        best = new Strike(mark, from.add(to.subtract(from).multiply(entry)), entry);
      }
    }
    return best;
  }

  /** Where along {@code from}-{@code to} the segment first enters {@code box}, as a share of its length; -1 when it misses. */
  static double entry(Box box, Vec3 from, Vec3 to) {
    double near = 0D;
    double far = 1D;
    double[] origin = {from.x(), from.y(), from.z()};
    double[] delta = {to.x() - from.x(), to.y() - from.y(), to.z() - from.z()};
    double[] minimum = {box.minX(), box.minY(), box.minZ()};
    double[] maximum = {box.maxX(), box.maxY(), box.maxZ()};
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(delta[axis]) <= 0.0000001D) {
        if (origin[axis] < minimum[axis] || origin[axis] > maximum[axis]) {
          return -1D;
        }
        continue;
      }
      double first = (minimum[axis] - origin[axis]) / delta[axis];
      double second = (maximum[axis] - origin[axis]) / delta[axis];
      near = Math.max(near, Math.min(first, second));
      far = Math.min(far, Math.max(first, second));
      if (near > far) {
        return -1D;
      }
    }
    return near;
  }

  private static Mark find(List<Mark> marks, UUID id) {
    for (Mark mark : marks) {
      if (mark.id().equals(id)) {
        return mark;
      }
    }
    return null;
  }

  /** A creature the flight can strike: its id, collision box and how long a hit keeps it from taking another. */
  public record Mark(UUID id, Box box, int maxNoDamageTicks) {
    public Vec3 feet() {
      return new Vec3((box.minX() + box.maxX()) * 0.5D, box.minY(), (box.minZ() + box.maxZ()) * 0.5D);
    }

    public Vec3 aim() {
      return feet().add(new Vec3(0D, box.height() * 0.6D, 0D));
    }
  }

  /** The flown line, and the points where it strikes a creature. */
  public record Path(List<Vec3> points, List<Vec3> hits) {
  }

  private record Strike(Mark mark, Vec3 at, double fraction) {
  }

  /** The tuning a shot flies with, as the server sends it to the shooter's client. */
  public record Settings(HeartseekerGuidance.Arc arc, double speed, int passes, double reseekRadius,
                         double exitDistance, double exitOffset, int maxTicksPerPass) {
    public void write(FxArgs.Builder args) {
      args.number("hs_arc", arc.initialArcDistance())
          .number("hs_control", arc.initialArcControlDistance())
          .number("hs_lunge", arc.lungeRadius())
          .number("hs_turn", arc.turnDegreesPerTick())
          .number("hs_lunge_turn", arc.lungeTurnDegreesPerTick())
          .number("hs_speed", speed)
          .integer("hs_passes", passes)
          .number("hs_reseek", reseekRadius)
          .number("hs_exit", exitDistance)
          .number("hs_offset", exitOffset)
          .integer("hs_ticks", maxTicksPerPass);
    }

    /** The settings written by {@link #write}; {@code launchSpeed} replaces the speed when it is positive. */
    public static Settings read(FxArgs args, double launchSpeed) {
      HeartseekerGuidance.Arc arc = new HeartseekerGuidance.Arc(args.number("hs_arc", 12D),
          args.number("hs_control", 8D), args.number("hs_lunge", 2.5D), args.number("hs_turn", 10D),
          args.number("hs_lunge_turn", 18D));
      double speed = launchSpeed > 0D ? HeartseekerFlightMath.seekSpeed(launchSpeed) : args.number("hs_speed", 1.5D);
      return new Settings(arc, speed, args.integer("hs_passes", 0), args.number("hs_reseek", 12D),
          args.number("hs_exit", 8D), args.number("hs_offset", 0.35D), args.integer("hs_ticks", 160));
    }
  }
}
