package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Blocking, third ability: Lightning Rod answers blocked hits with Storm Strike's bolt. */
class LightningRodTest {
  @TempDir
  Path data;

  private GuardRig rig;

  @BeforeEach
  void start() {
    rig = new GuardRig(data);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBlockedArrowStrikesItsShooterWithinRangeWetOrDry() {
    learn(1);
    FakeLiving skeleton = rig.skeleton(12D);

    rig.blockedShot(skeleton, 4D);
    rig.sea.bench.advance(2);

    assertThat(SeaborneWet.isWet(rig.player)).isFalse();
    assertThat(rig.strikes()).isEqualTo(1);
    assertThat(skeleton.damageTaken()).isCloseTo(SeaborneKit.stormDamage(rig.player), within(1.0E-9D));
  }

  @Test
  void aShooterOutsideRangeIsNotStruck() {
    learn(1);
    FakeLiving skeleton = rig.skeleton(20D);

    rig.blockedShot(skeleton, 4D);
    rig.sea.bench.advance(2);

    assertThat(rig.strikes()).isZero();
    assertThat(skeleton.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelReachesFartherArchers() {
    learn(2);
    FakeLiving skeleton = rig.skeleton(20D);

    rig.blockedShot(skeleton, 4D);
    rig.sea.bench.advance(2);

    assertThat(rig.strikes()).isEqualTo(1);
  }

  @Test
  void theSameShooterIsStruckAtMostOnceEveryTwoSeconds() {
    learn(3);
    FakeLiving skeleton = rig.skeleton(10D);
    FakeLiving other = rig.skeleton(14D);

    rig.blockedShot(skeleton, 4D);
    rig.blockedShot(skeleton, 4D);
    rig.blockedShot(other, 4D);

    assertThat(rig.strikes()).isEqualTo(2);
  }

  @Test
  void aMeleeAttackerIsStruckOnTheFirstBlockThenByCadence() {
    learn(1);
    FakeLiving zombie = rig.zombie(2D);

    rig.blockedMelee(zombie, 3D);
    int afterFirst = rig.strikes();
    rig.blockedMelee(zombie, 3D);
    rig.blockedMelee(zombie, 3D);
    int afterThird = rig.strikes();
    rig.blockedMelee(zombie, 3D);

    assertThat(afterFirst).isEqualTo(1);
    assertThat(afterThird).isEqualTo(1);
    assertThat(rig.strikes()).isEqualTo(2);
  }

  @Test
  void theTopLevelPerfectGuardAlwaysStrikes() {
    learn(3);
    rig.mirrorGuard();
    FakeLiving zombie = rig.zombie(2D);
    rig.blockedMelee(zombie, 3D);
    assertThat(rig.strikes()).isEqualTo(1);

    rig.raiseShield();
    rig.blockedMelee(zombie, 3D);

    assertThat(rig.strikes()).isEqualTo(2);
  }

  @Test
  void belowTheTopLevelAPerfectGuardFollowsTheCadence() {
    learn(2);
    rig.mirrorGuard();
    FakeLiving zombie = rig.zombie(2D);
    rig.blockedMelee(zombie, 3D);

    rig.raiseShield();
    rig.blockedMelee(zombie, 3D);

    assertThat(rig.strikes()).isEqualTo(1);
  }

  @Test
  void farmedMobsAreNeverStruck() {
    learn(3);

    rig.blockedMelee(rig.farmed(2D), 3D);
    rig.sea.bench.advance(2);

    assertThat(rig.strikes()).isZero();
  }

  @Test
  void aBlockOnTridentGuardStrikesToo() {
    learn(1);
    rig.sea.bench.kit.learn("seaborne", "blocking", AbilitySlot.FIRST, 1);
    rig.draw();
    FakeLiving zombie = rig.zombie(2D);

    assertThat(rig.melee(zombie, 3D).isCancelled()).isTrue();
    assertThat(rig.strikes()).isEqualTo(1);
  }

  private void learn(int level) {
    rig.sea.ability(AbilitySlot.THIRD, level, LightningRod.class);
    rig.arm();
  }
}
