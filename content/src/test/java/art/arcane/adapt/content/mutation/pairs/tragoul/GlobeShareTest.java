package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Globe of Pain, kept on a mutated Trag'oul line: its shares land as hits of their own and are not split again. */
class GlobeShareTest {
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
  void aShareIsOneHitThatGlobeDoesNotSplitAgain() {
    hits.learn(AbilitySlot.SECOND, 1);
    FakeLiving struck = hits.zombie(2.5D);
    FakeLiving left = hits.postingZombie(3.5D);
    FakeLiving right = hits.postingZombie(4.5D);

    EntityDamageByEntityEvent hit = hits.bench.kit.hit(hits.bench.player, struck, 12D, false);

    assertThat(hit.damage()).isLessThan(12D);
    assertThat(left.damageTaken()).isCloseTo(hit.damage(), within(1.0E-9D));
    assertThat(right.damageTaken()).isCloseTo(hit.damage(), within(1.0E-9D));
  }
}
