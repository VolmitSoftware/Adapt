package art.arcane.adapt.content.adaptation.hunter;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HunterRampTest {
  private static final UUID PLAYER = UUID.randomUUID();
  private static final UUID FIRST = UUID.randomUUID();
  private static final UUID SECOND = UUID.randomUUID();
  private static final long DECAY = 3500L;

  private final HunterRamp ramp = new HunterRamp(new HashMap<>());

  @Test
  void aSwitchRestartsTheRampUnlessHoldOnSwitchIsSet() {
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L);
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 100L);
    assertThat(ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 200L)).isEqualTo(1);

    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 300L);
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 400L);
    ramp.holdOnSwitch(PLAYER, true);
    assertThat(ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 500L)).isEqualTo(3);
    ramp.holdOnSwitch(PLAYER, false);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 600L)).isEqualTo(1);
  }

  @Test
  void holdKeepsTheRampPastItsDecayAndAcrossOneSwitch() {
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L);
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 100L);
    ramp.hold(PLAYER, 10_000L);
    assertThat(ramp.stacks(PLAYER, FIRST, DECAY, 8000L)).isEqualTo(2);
    assertThat(ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 8000L)).isEqualTo(3);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 8100L)).isEqualTo(1);
  }

  @Test
  void aDecayHoldKeepsOneTargetsStacksUntilItsTime() {
    ramp.set(PLAYER, FIRST, 4, 0L);
    ramp.holdDecay(PLAYER, FIRST, 6000L);
    assertThat(ramp.stacks(PLAYER, FIRST, DECAY, 5000L)).isEqualTo(4);
    assertThat(ramp.stacks(PLAYER, FIRST, DECAY, 6001L)).isZero();
  }

  @Test
  void rememberedStacksComeBackOnASwitchBackOnce() {
    ramp.remember(PLAYER, FIRST, 5, 10_000L);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L)).isEqualTo(5);
    ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 100L);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 200L)).isEqualTo(1);
  }

  @Test
  void aCarryStartsTheNextNewCreatureOnceAndIsCapped() {
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L);
    ramp.remember(PLAYER, null, 20, 10_000L);
    assertThat(ramp.hit(PLAYER, SECOND, 6, 1, DECAY, 100L)).isEqualTo(6);
    assertThat(ramp.hit(PLAYER, FIRST, 6, 1, DECAY, 200L)).isEqualTo(1);
  }

  @Test
  void aFloorAppliesToEveryRestartOnItsTargetUntilItEnds() {
    ramp.floor(PLAYER, FIRST, 3, 1000L);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L)).isEqualTo(3);
    ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 100L);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 200L)).isEqualTo(3);
    ramp.hit(PLAYER, SECOND, 10, 1, DECAY, 300L);
    assertThat(ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 2000L)).isEqualTo(1);
  }

  @Test
  void targetIsTheLastStruckWithinTheWindow() {
    ramp.hit(PLAYER, FIRST, 10, 1, DECAY, 0L);
    assertThat(ramp.target(PLAYER, 1000L, 500L)).isEqualTo(FIRST);
    assertThat(ramp.target(PLAYER, 1000L, 1500L)).isNull();
    assertThat(ramp.target(UUID.randomUUID(), 1000L, 0L)).isNull();
  }
}
