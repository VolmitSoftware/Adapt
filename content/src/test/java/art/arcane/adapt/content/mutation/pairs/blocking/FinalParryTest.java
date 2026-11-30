package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Trag'oul, third ability: Final Parry finishes a weakened mob on a parry. */
class FinalParryTest {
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
  void aParryKillsAMobAtAFifthOfItsHealthAndItsCorpseBursts() {
    shield.ability(AbilitySlot.THIRD, 1, FinalParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving bystander = shield.zombie(1.5D, 3.5D);
    attacker.setHealth(attacker.maxHealth() * 0.2D);

    shield.parry(attacker);
    shield.bench.advance(5);

    assertThat(attacker.damageTaken()).isGreaterThan(attacker.maxHealth());
    assertThat(bystander.damageTaken()).isPositive();
  }

  @Test
  void theTopLevelReachesAThirdOfHealthButTheFirstDoesNot() {
    shield.ability(AbilitySlot.THIRD, 3, FinalParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setHealth(attacker.maxHealth() * 0.28D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isGreaterThan(attacker.maxHealth());
  }

  @Test
  void aHealthyMobIsNotFinished() {
    shield.ability(AbilitySlot.THIRD, 3, FinalParry.class);
    FakeLiving healthy = shield.zombie(0.5D, 2.5D);

    shield.parry(healthy);

    assertThat(healthy.damageTaken()).isZero();
  }

  @Test
  void aBossIsNeverFinished() {
    shield.ability(AbilitySlot.THIRD, 3, FinalParry.class);
    FakeLiving boss = shield.zombie(0.5D, 2.5D);
    boss.trait(EntityTrait.BOSS);
    boss.setHealth(1D);

    shield.parry(boss);

    assertThat(boss.damageTaken()).isZero();
  }
}
