package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.HurtCooldownMob;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AbilityDamageTest {
  private final FakeWorld world = new FakeWorld("world");
  private final FakePlayer player = new FakePlayer("Striker", new Loc(world, 0D, 64D, 0D));
  private final HurtCooldownMob mob = HurtCooldownMob.zombie(world, 1D, 64D, 0D);
  private final HurtCooldownMob untouched = HurtCooldownMob.zombie(world, 2D, 64D, 0D);

  @Test
  void aSmallerStrikeInsideTheHurtCooldownLandsInFull() {
    mob.damage(8.1D, player);

    AbilityDamage.deal(mob, 3D, player);

    assertThat(mob.damageTaken()).isEqualTo(11.1D);
  }

  @Test
  void aLargerStrikeInsideTheHurtCooldownLandsInFull() {
    mob.damage(4D, player);

    AbilityDamage.deal(mob, 6D, player);

    assertThat(mob.damageTaken()).isEqualTo(10D);
  }

  @Test
  void aStrikeOutsideTheHurtCooldownLandsInFull() {
    AbilityDamage.deal(mob, 3D, player);

    assertThat(mob.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aStrikeLeavesTheHurtCooldownAsItWas() {
    mob.damage(8.1D, player);
    mob.tick(3);

    AbilityDamage.deal(mob, 12D, player);

    assertThat(mob.noDamageTicks()).isEqualTo(17);
    assertThat(mob.lastHurtAmount()).isEqualTo(8.1D);
  }

  @Test
  void aMeleeHitAfterAStrikeInsideItsCooldownDealsWhatItWouldWithoutTheStrike() {
    mob.damage(4D, player);
    untouched.damage(4D, player);
    mob.tick(3);
    untouched.tick(3);
    AbilityDamage.deal(mob, 9D, player);
    double struck = mob.damageTaken();
    mob.tick(2);
    untouched.tick(2);

    mob.damage(6D, player);
    untouched.damage(6D, player);

    assertThat(mob.damageTaken() - struck).isEqualTo(untouched.damageTaken() - 4D).isEqualTo(2D);
  }

  @Test
  void aMeleeHitAfterAStrikeOnAFreshTargetLandsInFull() {
    AbilityDamage.deal(mob, 3D, player);
    mob.tick(5);

    mob.damage(6D, player);

    assertThat(mob.damageTaken()).isEqualTo(9D);
  }

  @Test
  void aRepeatingStrikeTakesTheHurtCooldownLikeAnyHit() {
    mob.damage(6D, player);
    mob.tick(2);

    AbilityDamage.repeat(mob, 2D, player);
    double smaller = mob.damageTaken();
    AbilityDamage.repeat(mob, 8D, player);

    assertThat(smaller).isEqualTo(6D);
    assertThat(mob.damageTaken()).isEqualTo(8D);
  }

  @Test
  void aRepeatingStrikeDealsNoMorePerSecondThanAPlainHitWhileTheAttackerSwings() {
    for (int tick = 0; tick < 60; tick++) {
      if (tick % 12 == 0) {
        mob.damage(5D, player);
        untouched.damage(5D, player);
      }
      if (tick % 4 == 0) {
        AbilityDamage.repeat(mob, 1.5D, player);
        untouched.damage(1.5D, player);
      }
      mob.tick(1);
      untouched.tick(1);
    }

    assertThat(mob.damageTaken()).isCloseTo(untouched.damageTaken(), within(1.0E-9D));
  }

  @Test
  void armorAndProtectionStillApplyToAStrike() {
    mob.reduce(0.4D);
    mob.damage(8D, player);

    AbilityDamage.deal(mob, 5D, player);

    assertThat(mob.damageTaken()).isCloseTo(4.8D + 3D, within(1.0E-9D));
  }

  @Test
  void aRaisedShieldStopsAStrike() {
    mob.block();

    AbilityDamage.deal(mob, 5D, player);
    AbilityDamage.repeat(mob, 5D, player);

    assertThat(mob.damageTaken()).isZero();
  }
}
