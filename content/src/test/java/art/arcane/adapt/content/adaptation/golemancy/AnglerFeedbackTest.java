package art.arcane.adapt.content.adaptation.golemancy;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AnglerFeedbackTest {
  @Test
  void theBobberWaitsAsLongAsTheWorkerDoesBeforeTheNextCatch() {
    assertThat(AnglerFeedback.waitTicks(400, 1D)).isEqualTo(400);
    assertThat(AnglerFeedback.waitTicks(400, 0.5D)).isEqualTo(800);
    assertThat(AnglerFeedback.waitTicks(400, 0D)).isEqualTo(400);
    assertThat(AnglerFeedback.waitTicks(0, 1D)).isEqualTo(1);
  }

  @Test
  void theBiteComesJustBeforeTheCatchButNeverBeforeTheBobberSettles() {
    assertThat(AnglerFeedback.biteDelay(400)).isEqualTo(388);
    assertThat(AnglerFeedback.biteDelay(10)).isEqualTo(7);
  }
}
