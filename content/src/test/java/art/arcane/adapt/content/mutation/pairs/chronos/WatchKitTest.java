package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WatchKitTest {
  @Test
  void freezingCountsAsHarmfulLikeTheOtherDebuffs() {
    assertThat(WatchKit.HARMFUL).contains(Id.minecraft("slowness"), Id.minecraft("weaving"), Id.minecraft("freezing"));
  }
}
