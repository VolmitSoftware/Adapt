package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Trag'oul, first ability: Leeching Guard drains blocked attackers to heal you. */
class LeechingGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aHeavyBlowHasACappedDrain() {
    shield.ability(AbilitySlot.FIRST, 3, LeechingGuard.class);
    shield.bench.player.setHealth(5D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 80D);
    assertThat(attacker.damageTaken()).isEqualTo(6.25D);
    assertThat(shield.bench.player.health()).isEqualTo(11.25D);
  }

  @Test
  void aBlockedHitDrainsHalfOfWillOfPain() {
    shield.ability(AbilitySlot.FIRST, 1, LeechingGuard.class);
    shield.bench.player.setHealth(10D);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.damageTaken()).isCloseTo(0.625D, within(0.001D));
    assertThat(shield.bench.player.health()).isCloseTo(10.625D, within(0.001D));
  }

  @Test
  void aTopLevelCounterHealsAThirdOfItsDamage() {
    shield.ability(AbilitySlot.FIRST, 3, LeechingGuard.class);
    shield.bench.player.setHealth(10D);
    shield.stacks(4);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(shield.bench.player.health()).isCloseTo(10D + (4D * 0.35D), within(0.001D));
  }

  @Test
  void aFullHealthPlayerHealsNothingAndTheDrainWaitsItsTurn() {
    shield.ability(AbilitySlot.FIRST, 1, LeechingGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 4D);
    assertThat(attacker.damageTaken()).isZero();

    shield.bench.player.setHealth(10D);
    shield.blocked(attacker, 4D);
    shield.blocked(attacker, 4D);
    assertThat(shield.bench.player.health()).isCloseTo(10.625D, within(0.001D));
  }
}
