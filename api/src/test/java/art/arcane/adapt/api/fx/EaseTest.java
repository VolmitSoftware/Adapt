package art.arcane.adapt.api.fx;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The curves start at 0 and end at 1, the plain ones never turn back, and they match the copies they replaced. */
class EaseTest {
  private static final List<Ease> STEADY = List.of(Ease.LINEAR, Ease.SMOOTH, Ease.IN_QUAD, Ease.OUT_QUAD,
      Ease.IN_OUT_QUAD, Ease.IN_CUBIC, Ease.OUT_CUBIC, Ease.IN_OUT_CUBIC, Ease.IN_SINE, Ease.OUT_SINE, Ease.IN_OUT_SINE);

  @Test
  void everyCurveRunsFromZeroToOne() {
    for (Ease ease : STEADY) {
      assertThat(ease.apply(0D)).isCloseTo(0D, within(1.0E-12D));
      assertThat(ease.apply(1D)).isCloseTo(1D, within(1.0E-12D));
    }
    assertThat(Ease.OUT_BACK.apply(0D)).isCloseTo(0D, within(1.0E-12D));
    assertThat(Ease.OUT_BACK.apply(1D)).isCloseTo(1D, within(1.0E-12D));
  }

  @Test
  void thePlainCurvesNeverTurnBack() {
    for (Ease ease : STEADY) {
      double last = ease.apply(0D);
      for (int sample = 1; sample <= 200; sample++) {
        double value = ease.apply(sample / 200D);
        assertThat(value).isGreaterThanOrEqualTo(last);
        last = value;
      }
    }
  }

  @Test
  void theInOutCurvesPassTheMiddleAtHalf() {
    assertThat(Ease.SMOOTH.apply(0.5D)).isCloseTo(0.5D, within(1.0E-12D));
    assertThat(Ease.IN_OUT_QUAD.apply(0.5D)).isCloseTo(0.5D, within(1.0E-12D));
    assertThat(Ease.IN_OUT_CUBIC.apply(0.5D)).isCloseTo(0.5D, within(1.0E-12D));
    assertThat(Ease.IN_OUT_SINE.apply(0.5D)).isCloseTo(0.5D, within(1.0E-12D));
  }

  @Test
  void outBackOvershootsByTheUsualTenthAndMoreWithALargerOvershoot() {
    assertThat(peak(Ease.OUT_BACK)).isCloseTo(1.0998D, within(5.0E-4D));
    assertThat(peak(Ease.outBack(3D))).isGreaterThan(peak(Ease.OUT_BACK));
    for (int sample = 0; sample <= 20; sample++) {
      double t = sample / 20D;
      assertThat(Ease.outBack(0D).apply(t)).isCloseTo(Ease.OUT_CUBIC.apply(t), within(1.0E-12D));
    }
  }

  @Test
  void applyHoldsTheShareToZeroThroughOne() {
    assertThat(Ease.OUT_BACK.apply(-1D)).isEqualTo(Ease.OUT_BACK.curve(0D));
    assertThat(Ease.OUT_BACK.apply(2D)).isEqualTo(Ease.OUT_BACK.curve(1D));
    assertThat(Ease.IN_QUAD.curve(2D)).isEqualTo(4D);
  }

  @Test
  void theSharedCurvesMatchTheCopiesTheyReplaced() {
    DoubleUnaryOperator smoothstep = (double share) -> {
      double t = Math.max(0D, Math.min(1D, share));
      return t * t * (3D - (2D * t));
    };
    DoubleUnaryOperator outQuad = (double share) -> 1D - Math.pow(1D - share, 2D);
    DoubleUnaryOperator outCubic = (double t) -> {
      double inverse = 1D - t;
      return 1D - inverse * inverse * inverse;
    };
    DoubleUnaryOperator inCubic = (double t) -> t * t * t;
    DoubleUnaryOperator outBack = (double t) -> {
      double c1 = 1.70158D;
      double c3 = c1 + 1D;
      double shifted = t - 1D;
      return 1D + c3 * shifted * shifted * shifted + c1 * shifted * shifted;
    };
    for (int sample = -10; sample <= 110; sample++) {
      double share = sample / 100D;
      double held = Math.max(0D, Math.min(1D, share));
      assertThat(Ease.SMOOTH.apply(share)).isEqualTo(smoothstep.applyAsDouble(share));
      assertThat(Ease.OUT_QUAD.apply(held)).isCloseTo(outQuad.applyAsDouble(held), within(1.0E-15D));
      assertThat(Ease.OUT_CUBIC.apply(held)).isEqualTo(outCubic.applyAsDouble(held));
      assertThat(Ease.IN_CUBIC.apply(held)).isEqualTo(inCubic.applyAsDouble(held));
      assertThat(Ease.OUT_BACK.apply(held)).isEqualTo(outBack.applyAsDouble(held));
      float narrow = (float) held;
      float inverse = 1.0F - narrow;
      assertThat((float) Ease.OUT_CUBIC.apply(narrow)).isCloseTo(1.0F - inverse * inverse * inverse, within(1.0E-6F));
    }
  }

  private static double peak(Ease ease) {
    double peak = 0D;
    for (int sample = 0; sample <= 1000; sample++) {
      peak = Math.max(peak, ease.apply(sample / 1000D));
    }
    return peak;
  }
}
