package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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

  /** Crimson Tide's own thorns (3) and the rim's reply capped at x1 (3): a player never takes the x2 a mob does. */
  private static final double PLAYER_TOTAL = 6D;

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

  private SpikedRim rim() {
    return (SpikedRim) hits.bench.kit.adaptation("tragoul", "blocking", AbilitySlot.FIRST).getSignature();
  }

  @Test
  void aMobIsWeakenedFromTheSecondLevel() {
    hits.learn(AbilitySlot.FIRST, 2);
    hits.tide(1);
    FakeLiving blocked = hits.zombie(2.5D);
    rim().getConfig().frailtyTicksByLevel = new int[]{0, 33, 33};

    hits.struck(blocked, 6D, 6D);

    assertThat(blocked.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(33);
  }

  @Test
  void aPlayerTakesNormalThornsAtTheTopLevelAndIsNotWeakened() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    FakePlayer rival = hits.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rim().getConfig().frailtyTicksByLevel = new int[]{33, 33, 33};

    hits.struck(rival, 6D, 6D);

    assertThat(rival.damageTaken()).isCloseTo(PLAYER_TOTAL, within(1.0E-9D));
    assertThat(rival.effect(Id.minecraft("weakness")) == null || rival.effect(Id.minecraft("weakness")).durationTicks() != 33).isTrue();
  }

  @Test
  void aPlayerHittingTheShieldTwiceInASecondTakesThornsOnce() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    FakePlayer rival = hits.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    hits.struck(rival, 6D, 6D);
    hits.struck(rival, 6D, 6D);

    assertThat(rival.damageTaken()).isCloseTo(PLAYER_TOTAL, within(1.0E-9D));
  }

  @Test
  void aMobHittingTheShieldAtTheTopLevelIsAnsweredAgainAfterHalfASecond() throws InterruptedException {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    FakeLiving blocked = hits.zombie(2.5D);

    hits.struck(blocked, 6D, 6D);
    Thread.sleep(700L);
    hits.struck(blocked, 6D, 6D);

    assertThat(blocked.damageTaken()).isGreaterThan(6D);
  }
}
