package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Golemancy, third ability: Pointed Gaze sends golems after a watched hostile. */
class PointedGazeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillGolemancy.class));
    DiscoveryMob.zombie(bench, 0.5D, 4.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelSignalsFasterAndFarther() {
    PointedGaze gaze = learn(3);

    assertThat(gaze.gazeMillis(3)).isLessThan(gaze.gazeMillis(1));
    assertThat(gaze.reach(3)).isGreaterThan(gaze.reach(1));
  }

  @Test
  void aGazeWithNoGolemsSendsNothing() {
    PointedGaze gaze = learn(1);
    gaze.getConfig().gazeMillisByLevel = new long[]{0L, 0L, 0L};

    gaze.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItSendsNothing() {
    bench.kit.mutate("discovery", "golemancy");
    PointedGaze gaze = bench.handler("discovery", "golemancy", AbilitySlot.THIRD, PointedGaze.class);

    gaze.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private PointedGaze learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "golemancy", AbilitySlot.THIRD, PointedGaze.class);
  }
}
