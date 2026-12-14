package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GolemActingTest {
  @Test
  void aWindUpLastsTheWholePulsesThatCoverIt() {
    assertThat(GolemActing.onPulse(4, 5)).isEqualTo(5);
    assertThat(GolemActing.onPulse(8, 5)).isEqualTo(10);
    assertThat(GolemActing.onPulse(5, 5)).isEqualTo(5);
    assertThat(GolemActing.onPulse(8, 1)).isEqualTo(8);
    assertThat(GolemActing.onPulse(0, 5)).isEqualTo(5);
  }

  @Test
  void anIronGolemStartsItsSwingEarlyEnoughForItsArmsToComeDownOnTheAct() {
    assertThat(GolemActing.lead(GolemBody.IRON)).isGreaterThan(GolemActing.lead(GolemBody.BONE));
  }

  @Test
  void theTossPopsOutArcsAndShrinksIntoTheChest() {
    Vec3 path = new Vec3(2D, -0.5D, 0D);
    int ticks = GolemActing.TOSS_TICKS;
    Transform start = GolemActing.tossPose(0, ticks, path);
    Transform middle = GolemActing.tossPose(ticks / 2, ticks, path);
    Transform end = GolemActing.tossPose(ticks, ticks, path);

    assertThat(start.scale().x()).isLessThan(0.01D);
    assertThat(middle.scale().x()).isEqualTo(0.4D, within(1.0E-9D));
    assertThat(middle.translation().y()).isGreaterThan(Math.max(0D, path.y()));
    assertThat(end.scale().x()).isLessThan(0.01D);
    assertThat(end.translation().x()).isEqualTo(path.x(), within(1.0E-9D));
    assertThat(end.translation().y()).isEqualTo(path.y(), within(1.0E-9D));
  }

  @Test
  void theTossNeverShrinksBeforeItsLastTwoTicks() {
    Vec3 path = new Vec3(1D, 0D, 1D);
    for (int tick = 2; tick <= GolemActing.TOSS_TICKS - 2; tick++) {
      assertThat(GolemActing.tossPose(tick, GolemActing.TOSS_TICKS, path).scale().x()).isEqualTo(0.4D, within(1.0E-9D));
    }
  }
}
