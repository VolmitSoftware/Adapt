package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Where the statue's parts stand: four side plates and a lid of the body's block that close into a one-block cube on
 * the golem's footprint, and the cube itself as it is carried off. Distances are to a plate's outer face, so
 * plates at {@link #FACE} are exactly the cube's faces and the swap between them shows no seam.
 */
final class PackPlates {
  static final double FAR = 1.4D;
  static final double GATHER = 0.62D;
  static final double PULL = 0.68D;
  static final double FACE = 0.5D;
  static final double HOVER = 1.3D;
  static final double RISE_DEPTH = 1.0D;
  static final double TOP = 1.0D;
  static final double THICK = 0.0625D;
  static final double GONE = 0.001D;
  static final double SETTLE_YAW = 15D;
  static final double LID_TURN = 45D;
  static final double ABORT_TIP = 70D;
  static final int ABORT_TICKS = 6;
  private static final Vec3 SIDE_PIVOT = new Vec3(0.5D, 0D, 1D);
  private static final Vec3 LID_PIVOT = new Vec3(0.5D, 1D, 0.5D);
  private static final Vec3 BASE_PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 CENTRE_PIVOT = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 SOUTH = new Vec3(0D, 0D, 1D);

  private PackPlates() {
  }

  /** One plate: its outer face {@code out} from the centre, raised {@code lift}, turned {@code yaw} and tipped {@code tip} degrees, at {@code size}. */
  record Slab(double out, double lift, double yaw, double tip, double size) {
    Slab with(double newOut, double newLift, double newTip, double newSize) {
      return new Slab(newOut, newLift, yaw, newTip, newSize);
    }
  }

  /** A side plate on face {@code face}: 0 south, 1 east, 2 north, 3 west. Tipping swings the top outward about the bottom outer edge. */
  static Transform side(int face, Slab slab) {
    Quat facing = yaw(face * 90D);
    Vec3 out = DisplayRig.rotate(facing, SOUTH).multiply(slab.out()).add(0D, slab.lift(), 0D);
    Quat turn = DisplayRig.multiply(yaw((face * 90D) + slab.yaw()), tip(slab.tip()));
    double size = Math.max(GONE, slab.size());
    return DisplayRig.pinned(out, turn, new Vec3(size, size, THICK * size), SIDE_PIVOT);
  }

  /** The lid, its top face {@code lift} above the ground. */
  static Transform lid(Slab slab) {
    Quat turn = DisplayRig.multiply(yaw(slab.yaw()), tip(slab.tip()));
    double size = Math.max(GONE, slab.size());
    return DisplayRig.pinned(new Vec3(0D, slab.lift(), 0D), turn, new Vec3(size, THICK * size, size), LID_PIVOT);
  }

  /** The closed cube standing on its footprint, sized per axis about its base and rocked {@code rock} degrees side to side as its face sees it. */
  static Transform cube(Vec3 scale, Quat facing, double rock) {
    return DisplayRig.pinned(Vec3.ZERO, DisplayRig.multiply(facing, roll(rock)), scale, BASE_PIVOT);
  }

  static Transform cube(Quat facing) {
    return cube(new Vec3(1D, 1D, 1D), facing, 0D);
  }

  static Transform hidden() {
    return DisplayRig.pinned(new Vec3(0D, 0.5D, 0D), Quat.IDENTITY, new Vec3(GONE, GONE, GONE), BASE_PIVOT);
  }

  /** The closed cube held about its centre at {@code centre}, at {@code size}, turned {@code turnDegrees} from its facing. */
  static Transform held(Vec3 centre, double size, Quat facing, double turnDegrees) {
    double scale = Math.max(GONE, size);
    return DisplayRig.pinned(centre, DisplayRig.multiply(yaw(turnDegrees), facing), new Vec3(scale, scale, scale), CENTRE_PIVOT);
  }

  static Quat yaw(double degrees) {
    return Quat.axisAngle(0F, 1F, 0F, (float) Math.toRadians(degrees));
  }

  /** The block-facing yaw nearest to {@code degrees}, so the statue's face looks the owner's way and stays on the grid. */
  static Quat facing(double degrees) {
    return yaw(Math.round(degrees / 90D) * 90D);
  }

  private static Quat roll(double degrees) {
    return Quat.axisAngle(0F, 0F, 1F, (float) Math.toRadians(degrees));
  }

  private static Quat tip(double degrees) {
    return Quat.axisAngle(1F, 0F, 0F, (float) Math.toRadians(degrees));
  }

  /**
   * Side plate {@code plate} at {@code tick} of the gather and slam. A plate that {@code rises} comes up out of the
   * ground at its gather distance instead of flying in, so the one between the golem and its owner never looms.
   */
  static Slab gatherSide(PackBeats beats, int plate, int tick, boolean rises) {
    int leaves = beats.arrivals()[plate];
    int lands = leaves + beats.travel();
    if (tick < leaves) {
      return rises ? new Slab(GATHER, -RISE_DEPTH, 0D, 0D, GONE) : new Slab(FAR, 0D, SETTLE_YAW, 0D, GONE);
    }
    if (tick < lands) {
      double share = Ease.OUT_CUBIC.apply((tick - leaves) / (double) beats.travel());
      if (rises) {
        return new Slab(GATHER, -RISE_DEPTH * (1D - share), 0D, 0D, Math.max(GONE, share));
      }
      return new Slab(FAR + ((GATHER - FAR) * share), 0D, SETTLE_YAW * (1D - share), 0D, Math.max(GONE, share));
    }
    return new Slab(close(beats, tick, GATHER, PULL, FACE), 0D, 0D, 0D, 1D);
  }

  /** The lid at {@code tick}: it shows over the golem once the ring has grown, hovers, then drops onto the plates. */
  static Slab gatherLid(PackBeats beats, int tick) {
    int shows = beats.grow();
    int shown = shows + beats.travel();
    if (tick < shows) {
      return new Slab(0D, HOVER, LID_TURN, 0D, GONE);
    }
    if (tick < shown) {
      double share = Ease.OUT_CUBIC.apply((tick - shows) / (double) beats.travel());
      return new Slab(0D, HOVER, LID_TURN * (1D - share), 0D, Math.max(GONE, share));
    }
    return new Slab(0D, close(beats, tick, HOVER, HOVER + (PULL - GATHER), TOP), 0D, 0D, 1D);
  }

  /** The tipped, shrinking abort of a plate that stood at {@code from}, starting {@code delay} ticks in. */
  static Slab abort(Slab from, int delay, int tick) {
    double share = Ease.IN_QUAD.apply((tick - delay) / (double) ABORT_TICKS);
    return from.with(from.out(), from.lift(), from.tip() + (ABORT_TIP * share), from.size() * (1D - share));
  }

  private static double close(PackBeats beats, int tick, double gather, double pulled, double shut) {
    int windUp = beats.windUp();
    if (tick <= windUp) {
      return gather;
    }
    boolean pulls = beats.pulled() > windUp;
    if (pulls && tick <= beats.pulled()) {
      return gather + ((pulled - gather) * Ease.OUT_QUAD.apply((tick - windUp) / (double) (beats.pulled() - windUp)));
    }
    double from = pulls ? pulled : gather;
    int start = pulls ? beats.pulled() : windUp;
    if (tick >= beats.slam()) {
      return shut;
    }
    return from + ((shut - from) * Ease.IN_CUBIC.apply((tick - start) / (double) (beats.slam() - start)));
  }
}
