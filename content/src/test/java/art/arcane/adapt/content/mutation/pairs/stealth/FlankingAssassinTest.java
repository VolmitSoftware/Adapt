package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Golemancy, third ability: Flanking Assassin lets Death Mark execute what is fighting your golem. */
class FlankingAssassinTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FlankingAssassin flank;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillGolemancy.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "golemancy", AbilitySlot.THIRD, level);
    flank = bench.handler("stealth", "golemancy", AbilitySlot.THIRD, FlankingAssassin.class);
    bench.upgrade("stealth", DeathMark.class, 1);
  }

  private StealthPairMob engaged(GolemHandle golem) {
    StealthPairMob mob = PairTests.mob(bench);
    mob.setHealth(20D);
    mob.setTarget(golem.entity());
    bench.adapt.post(new EntityTargetEvent(mob, golem.entity(), EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));
    return mob;
  }

  @Test
  void aMobOnYourGolemForHalfASecondCountsAsUnseenAndDeathMarkExecutesIt() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D));
      clock.advance(500L);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(20D);
    }
  }

  @Test
  void aMobThatJustTurnedOnTheGolemStillCountsAsSeen() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D));
      clock.advance(499L);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
    }
  }

  @Test
  void theHalfSecondIsTheSameAtEveryLevel() {
    learn(3);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D));
      clock.advance(300L);
      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
      clock.advance(200L);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(20D);
    }
  }

  @Test
  void theFlankCooldownIsSeparateFromDeathMarks() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(4D);
      StealthPairMob first = engaged(golem);
      clock.advance(500L);
      bench.kit.hit(bench.player, first, 4D, false);
      assertThat(bench.ready(flank)).as("flank cooling").isFalse();

      PairTests.unseen(bench);
      StealthPairMob stranger = PairTests.mob(bench);
      stranger.setHealth(20D);

      assertThat(bench.kit.hit(bench.player, stranger, 4D, false).damage()).as("Death Mark's own cooldown is untouched").isEqualTo(20D);
    }
  }

  @Test
  void theFlankCooldownIsFourThreeAndTwoSeconds() {
    learn(1);
    assertThat(flank.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(flank.cooldownMillis(2)).isEqualTo(3_000L);
    assertThat(flank.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void deathMarksHealthCapStillApplies() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob big = engaged(golems.golem(4D));
      big.setAttributeBase(Attributes.MAX_HEALTH, 400D);
      big.setHealth(400D);
      clock.advance(600L);

      assertThat(bench.kit.hit(bench.player, big, 4D, false).damage()).isEqualTo(4D);
      assertThat(bench.ready(flank)).as("a refused hit costs no cooldown").isTrue();
    }
  }

  @Test
  void aMobFightingSomeoneElsesGolemIsNotExecuted() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D, UUID.randomUUID()));
      clock.advance(600L);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
    }
  }

  @Test
  void playersAreNeverExecuted() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      engaged(golems.golem(4D));
      FakePlayer other = bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);
      clock.advance(600L);

      assertThat(bench.kit.hit(bench.player, other, 4D, false).damage()).isEqualTo(4D);
    }
  }

  @Test
  void withoutDeathMarkThereIsNothingToExecuteWith() {
    bench.ability("stealth", "golemancy", AbilitySlot.THIRD, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D));
      clock.advance(600L);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
