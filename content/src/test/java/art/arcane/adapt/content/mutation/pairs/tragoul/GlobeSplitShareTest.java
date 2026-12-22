package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Globe of Pain's even split replaced by a pair's share of the hit. */
class GlobeSplitShareTest {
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
  void everyTargetTakesTheShareOfTheHitInsteadOfAnEqualPart() {
    hits.learn(AbilitySlot.SECOND, 1);
    int level = ThornsHits.level(hits.bench.player, TragoulGlobe.ID);
    FakeLiving struck = hits.zombie(2.5D);
    FakeLiving left = hits.postingZombie(3.5D);
    FakeLiving right = hits.postingZombie(4.5D);

    try (Share share = new Share(0.5D)) {
      EntityDamageByEntityEvent hit = hits.bench.kit.hit(hits.bench.player, struck, 12D, false);

      assertThat(hit.damage()).isCloseTo(6D + level, within(1.0E-9D));
      assertThat(left.damageTaken()).isCloseTo(hit.damage(), within(1.0E-9D));
      assertThat(right.damageTaken()).isCloseTo(hit.damage(), within(1.0E-9D));
    }
  }

  @Test
  void aCancelledShareLeavesTheEvenSplit() {
    hits.learn(AbilitySlot.SECOND, 1);
    int level = ThornsHits.level(hits.bench.player, TragoulGlobe.ID);
    new Share(0.5D).close();
    FakeLiving struck = hits.zombie(2.5D);
    hits.postingZombie(3.5D);
    hits.postingZombie(4.5D);

    EntityDamageByEntityEvent hit = hits.bench.kit.hit(hits.bench.player, struck, 12D, false);

    assertThat(hit.damage()).isCloseTo(4D + level, within(1.0E-9D));
  }

  private static final class Share implements AutoCloseable {
    private final Subscription subscription;

    private Share(double share) {
      subscription = TragoulGlobe.splitShare(Id.adapt("test/share"), (PlayerRef player, Double hit) -> share);
    }

    @Override
    public void close() {
      subscription.cancel();
    }
  }
}
