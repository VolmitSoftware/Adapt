package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.platform.entity.EntityTrait;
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

/** Herbalism leading Chronos, second ability: Autumn Fuse ages the monsters a Time Bomb catches. */
class AutumnFuseTest {
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int AGING_TICKS = 80;

  @TempDir
  Path data;

  private HerbalismChronosBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismChronosBench(data);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void aThrownTimeBombAgesTheMonstersItCatchesOverFourSeconds() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 1, AutumnFuse.class);
    FakeLiving zombie = pair.zombie(5.5D, 0.5D);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.timeBomb(5.5D, 1.5D);

      assertThat(cues.sent(AutumnFuse.CUE)).isTrue();
      assertThat(zombie.effect(WEAKNESS).amplifier()).isEqualTo(1);
      assertThat(zombie.effect(SLOWNESS).amplifier()).isZero();
      pair.bench.advance(AGING_TICKS / 2);
      double halfway = 20D - zombie.health();
      pair.bench.advance(AGING_TICKS / 2);

      double expected = 20D * fuse.getConfig().shareByLevel[0];
      assertThat(halfway).isCloseTo(expected / 2D, within(1.0E-6D));
      assertThat(20D - zombie.health()).isCloseTo(expected, within(1.0E-6D));
      assertThat(cues.sent(AutumnFuse.AGED_CUE)).isTrue();
    }
  }

  @Test
  void aHigherLevelTakesALargerShareInAWiderRadius() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 3, AutumnFuse.class);
    pair.bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = pair.zombie(5.5D, 0.5D);

    fuse.burst(pair.bench.player, pair.at(0.5D, 0.5D));
    pair.bench.advance(AGING_TICKS);

    assertThat(20D - zombie.health()).isCloseTo(20D * fuse.getConfig().shareByLevel[2], within(1.0E-6D));
  }

  @Test
  void theDamageIsCappedAndBossesTakeAQuarter() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 1, AutumnFuse.class);
    FakeLiving brute = pair.mob("ravager", 0.5D, 3.5D, 100D, EntityTrait.MONSTER,
        EntityTrait.ENEMY);
    FakeLiving warden = pair.boss(0.5D, -3.5D);

    assertThat(fuse.share(brute, 1)).isCloseTo(fuse.getConfig().capByLevel[0], within(1.0E-9D));
    assertThat(fuse.share(warden, 1)).isCloseTo(fuse.getConfig().capByLevel[0] * fuse.getConfig().bossScale,
        within(1.0E-9D));
  }

  @Test
  void playersLoseAtMostFour() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 3, AutumnFuse.class);
    FakePlayer rival = pair.other("Rival", 2.5D, 0.5D);
    rival.setHealth(20D);

    assertThat(fuse.share(rival, 3)).isCloseTo(20D * fuse.getConfig().pvpShare, within(1.0E-9D));
    fuse.getConfig().pvpShare = 0.5D;
    assertThat(fuse.share(rival, 3)).isEqualTo(fuse.getConfig().pvpCap);
  }

  @Test
  void eachMonsterAgesAtMostOnceInTheGate() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 1, AutumnFuse.class);
    pair.bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving zombie = pair.zombie(2.5D, 0.5D);

    fuse.burst(pair.bench.player, pair.at(0.5D, 0.5D));
    fuse.burst(pair.bench.player, pair.at(0.5D, 0.5D));
    pair.bench.advance(AGING_TICKS);

    assertThat(20D - zombie.health()).isCloseTo(20D * fuse.getConfig().shareByLevel[0], within(1.0E-6D));
  }

  @Test
  void onlyWithFrozenMomentsTimeBomb() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 3, AutumnFuse.class);
    FakeLiving zombie = pair.zombie(2.5D, 0.5D);

    fuse.burst(pair.bench.player, pair.at(0.5D, 0.5D));
    pair.bench.advance(AGING_TICKS);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void passiveCreaturesAreNotAged() {
    AutumnFuse fuse = pair.learn(AbilitySlot.SECOND, 3, AutumnFuse.class);
    pair.bench.upgrade("chronos", FrozenMoment.class, 1);
    FakeLiving cow = pair.cow(2.5D, 0.5D);

    fuse.burst(pair.bench.player, pair.at(0.5D, 0.5D));
    pair.bench.advance(AGING_TICKS);

    assertThat(cow.health()).isEqualTo(10D);
  }
}
