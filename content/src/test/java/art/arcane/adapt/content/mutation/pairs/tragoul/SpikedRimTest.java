package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Blocking, first ability: Spiked Rim sends Thorns back for blocked hits. */
class SpikedRimTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void aBlockedHitIsSentBackByThornsAtTheFirstLevel() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    FakeLiving open = hits.zombie(2.5D);
    hits.struck(open, 6D, 0D);
    double tide = open.damageTaken();
    FakeLiving blocked = hits.zombie(-2.5D);

    hits.struck(blocked, 6D, 6D);

    assertThat(blocked.damageTaken()).isCloseTo(3D, within(1.0E-9D));
    assertThat(tide).isGreaterThan(0D);
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelHitsTwiceAsHard() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    FakeLiving open = hits.zombie(2.5D);
    hits.struck(open, 6D, 0D);
    FakeLiving blocked = hits.zombie(-2.5D);

    hits.struck(blocked, 6D, 6D);

    assertThat(blocked.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void withoutCrimsonTideABlockedHitSendsNothingBack() {
    hits.learn(AbilitySlot.FIRST, 3);
    FakeLiving blocked = hits.zombie(2.5D);

    hits.struck(blocked, 6D, 6D);

    assertThat(blocked.damageTaken()).isZero();
  }
}
