package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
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
import static org.mockito.Mockito.when;

/** Stealth leading Golemancy, second ability: Golem Cover turns a creature that spots you onto your golem. */
class GolemCoverTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemCover cover;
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
    bench.ability("stealth", "golemancy", AbilitySlot.SECOND, level);
    cover = bench.handler("stealth", "golemancy", AbilitySlot.SECOND, GolemCover.class);
    assertThat(cover).isNotNull();
  }

  @Test
  void aCreatureThatWouldTargetYouTargetsYourNearbyGolemInstead() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(5D);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);

      EntityTargetEvent e = PairTests.target(bench, mob, bench.player);

      assertThat(e.isCancelled()).isFalse();
      assertThat(e.target()).isSameAs(golem.entity());
    }
  }

  @Test
  void aCreatureIsTurnedAtMostOnceEveryTenSeconds() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(5D);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);
      PairTests.target(bench, mob, bench.player);

      clock.advance(9_900L);
      assertThat(PairTests.target(bench, mob, bench.player).target()).as("still within ten seconds").isSameAs(bench.player);

      clock.advance(200L);
      assertThat(PairTests.target(bench, mob, bench.player).target()).as("after ten seconds").isSameAs(golem.entity());
    }
  }

  @Test
  void withNoGolemInReachCreaturesFindYouAsNormal() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(20D);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);

      assertThat(PairTests.target(bench, mob, bench.player).target()).isSameAs(bench.player);
    }
  }

  @Test
  void aGolemFourteenBlocksAwayCoversYouFromLevelTwo() {
    learn(2);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(14D);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);

      assertThat(PairTests.target(bench, mob, bench.player).target()).isSameAs(golem.entity());
      assertThat(cover.getConfig().radiusByLevel).containsExactly(12D, 16D, 24D);
    }
  }

  @Test
  void aGolemFourteenBlocksAwayDoesNotCoverYouAtLevelOne() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(14D);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);

      assertThat(PairTests.target(bench, mob, bench.player).target()).isSameAs(bench.player);
    }
  }

  @Test
  void aGolemOfSomeoneElseOrOneAsleepDoesNotCoverYou() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(4D, UUID.randomUUID());
      GolemHandle asleep = golems.golem(5D);
      when(asleep.isDormant()).thenReturn(true);
      StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D);

      assertThat(PairTests.target(bench, mob, bench.player).target()).isSameAs(bench.player);
    }
  }

  @Test
  void playersAreNeverRedirected() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(5D);
      FakePlayer other = bench.platform.player("Other", 9D, SignatureBench.Y, 0.5D);

      EntityTargetEvent e = bench.adapt.post(new EntityTargetEvent(other, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

      assertThat(e.target()).isSameAs(bench.player);
    }
  }

  @Test
  void aGolemItselfIsNeverTurned() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle other = golems.golem(5D);
      golems.golem(6D);

      assertThat(PairTests.target(bench, (StealthPairMob) other.entity(), bench.player).target()).isSameAs(bench.player);
    }
  }

  @Test
  void theTurnPlaysItsCueOnTheGolem() {
    learn(1);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "golem_cover");
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(5D);
      PairTests.target(bench, StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 6D), bench.player);

      assertThat(cues).hasSize(1);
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
