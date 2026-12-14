package art.arcane.adapt.api.fx;

import org.jetbrains.annotations.ApiStatus;

/**
 * A curve taking a share of the way through a motion, 0 to 1, to how far the motion has got, 0 at the start and 1 at
 * the end. Pass one to a {@link RigTimeline} key, or {@link #apply} it to a share directly.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface Ease {
  Ease LINEAR = (double t) -> t;
  /** Slow at both ends: the classic smoothstep. */
  Ease SMOOTH = (double t) -> t * t * (3D - (2D * t));
  Ease IN_QUAD = (double t) -> t * t;
  Ease OUT_QUAD = (double t) -> 1D - ((1D - t) * (1D - t));
  Ease IN_OUT_QUAD = (double t) -> t < 0.5D ? 2D * t * t : 1D - (2D * (1D - t) * (1D - t));
  Ease IN_CUBIC = (double t) -> t * t * t;
  Ease OUT_CUBIC = (double t) -> 1D - ((1D - t) * (1D - t) * (1D - t));
  Ease IN_OUT_CUBIC = (double t) -> t < 0.5D ? 4D * t * t * t : 1D - (4D * (1D - t) * (1D - t) * (1D - t));
  Ease IN_SINE = (double t) -> 1D - Math.cos(t * Math.PI / 2D);
  Ease OUT_SINE = (double t) -> Math.sin(t * Math.PI / 2D);
  Ease IN_OUT_SINE = (double t) -> (1D - Math.cos(t * Math.PI)) / 2D;
  /** Runs about 10% past the end and settles back: {@link #outBack(double)} at the usual 1.70158. */
  Ease OUT_BACK = outBack(1.70158D);

  /** Runs past the end and settles back; a larger {@code overshoot} runs further, 0 is {@link #OUT_CUBIC}. */
  static Ease outBack(double overshoot) {
    double lift = overshoot + 1D;
    return (double t) -> {
      double s = t - 1D;
      return 1D + (lift * s * s * s) + (overshoot * s * s);
    };
  }

  /** The curve at {@code t}, taken as given; outside 0 to 1 it extends the formula. */
  double curve(double t);

  /** The curve at {@code share} held to 0 to 1. */
  default double apply(double share) {
    return curve(Math.max(0D, Math.min(1D, share)));
  }
}
