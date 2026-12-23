package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.platform.event.AdaptEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Marks on events hold across the copies a platform posts for one native event. */
class DispatchMarksTest {
  private static final class Hit extends AdaptEvent {
    private Hit copy() {
      Hit copy = new Hit();
      copy.setDispatchId(dispatchId());
      return copy;
    }
  }

  @Test
  void aMarkIsSeenOnEveryCopyOfTheSameEventAndOnNoOther() {
    DispatchMarks marks = new DispatchMarks();
    Hit hit = new Hit();

    marks.mark(hit);

    assertThat(marks.marked(hit.copy())).isTrue();
    assertThat(marks.marked(new Hit())).isFalse();
  }

  @Test
  void onlyTheNewestMarksAreKept() {
    DispatchMarks marks = new DispatchMarks();
    List<Hit> hits = new ArrayList<>();
    for (int i = 0; i <= DispatchMarks.KEPT; i++) {
      Hit hit = new Hit();
      hits.add(hit);
      marks.mark(hit);
    }

    assertThat(marks.marked(hits.getFirst())).isFalse();
    assertThat(marks.marked(hits.get(1))).isTrue();
    assertThat(marks.marked(hits.getLast())).isTrue();
  }
}
