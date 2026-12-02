package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Rewind on modded: the player runs back along their recorded way. The server grants the way as waypoints in the
 * tuning and enters {@link #TRACING}; each tick the client moves the body to its share of the way, without gravity or
 * collision, and the server replays the same step to check it. The last tick lands on the last waypoint.
 */
public final class ChronosTraceKernel implements MotionAbility {
  public static final Id ID = Id.adapt("chronos/rewind_trace");
  public static final int TRACING = 1;
  /** Most waypoints one grant carries: three scalars each, under the protocol's 64 per grant. */
  public static final int MAX_POINTS = 20;
  static final String POINTS = "points";
  static final String TICKS = "ticks";

  /** The tuning for a trace along {@code path} lasting {@code ticks}. */
  public static MotionTuning tuning(int level, List<Vec3> path, int ticks) {
    int points = Math.min(MAX_POINTS, path.size());
    Map<String, Double> scalars = new HashMap<>();
    scalars.put(POINTS, (double) points);
    scalars.put(TICKS, (double) Math.max(1, ticks));
    for (int index = 0; index < points; index++) {
      Vec3 point = path.get(points == path.size() ? index
          : (int) Math.round((double) index * (path.size() - 1) / (points - 1)));
      scalars.put("x" + index, point.x());
      scalars.put("y" + index, point.y());
      scalars.put("z" + index, point.z());
    }
    return new MotionTuning(level, scalars);
  }

  @Override
  public MotionResult step(MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) {
    MotionState aged = state.aged();
    if (aged.phase() != TRACING) {
      return MotionResult.pass(aged);
    }
    int ticks = (int) tuning.scalar(TICKS, 0D);
    int tick = Math.min(aged.phaseTicks(), ticks);
    Vec3 target = ticks < 1 ? null : at(tuning, (double) tick / ticks);
    if (target == null) {
      return MotionResult.pass(aged.enter(0, Vec3.ZERO));
    }
    MotionState next = tick >= ticks ? aged.enter(0, Vec3.ZERO) : aged;
    MotionResult moved = MotionResult.act(next, Vec3.ZERO).displacing(target.subtract(body.position()))
        .withGravity(0D).phasing(1);
    return tick % 2 == 1 ? moved.withCue(FxCue.of(ChronosCues.REWIND_TRACE)) : moved;
  }

  /** The point {@code share} (0 to 1) of the run along the granted waypoints, or null when they are unusable. */
  static @Nullable Vec3 at(MotionTuning tuning, double share) {
    int points = (int) tuning.scalar(POINTS, 0D);
    if (points < 2) {
      return null;
    }
    List<Vec3> way = new ArrayList<>(points);
    for (int index = 0; index < points; index++) {
      Vec3 point = point(tuning, index);
      if (point == null) {
        return null;
      }
      way.add(point);
    }
    return along(way, share);
  }

  /**
   * The point {@code share} (0 to 1) of a run along {@code way}. The run is paced by distance, not by waypoint, and
   * eases in and out, so waypoints bunched where the player once stood still do not make it stall and lurch.
   */
  public static Vec3 along(List<Vec3> way, double share) {
    double[] place = pace(way, share);
    Vec3 a = way.get((int) place[0]);
    Vec3 b = way.get(Math.min(way.size() - 1, (int) place[0] + 1));
    double t = place[1];
    return new Vec3(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
  }

  /**
   * Where {@code share} of a run along {@code way} falls: the index of the waypoint before it and how far (0 to 1)
   * it lies toward the next. A way with no length is paced by waypoint.
   */
  public static double[] pace(List<Vec3> way, double share) {
    int last = way.size() - 1;
    double clamped = Math.max(0D, Math.min(1D, share));
    if (last < 1) {
      return new double[]{0D, 0D};
    }
    double eased = clamped * clamped * (3D - (2D * clamped));
    double total = 0D;
    for (int index = 0; index < last; index++) {
      total += way.get(index).distance(way.get(index + 1));
    }
    if (total < 1.0E-6D) {
      double along = eased * last;
      int index = Math.min(last - 1, (int) Math.floor(along));
      return new double[]{index, along - index};
    }
    double target = eased * total;
    double walked = 0D;
    for (int index = 0; index < last; index++) {
      double length = way.get(index).distance(way.get(index + 1));
      if (length > 1.0E-9D && target <= walked + length) {
        return new double[]{index, (target - walked) / length};
      }
      walked += length;
    }
    return new double[]{last - 1, 1D};
  }

  private static @Nullable Vec3 point(MotionTuning tuning, int index) {
    double x = tuning.scalar("x" + index, Double.NaN);
    double y = tuning.scalar("y" + index, Double.NaN);
    double z = tuning.scalar("z" + index, Double.NaN);
    return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) ? new Vec3(x, y, z) : null;
  }
}
