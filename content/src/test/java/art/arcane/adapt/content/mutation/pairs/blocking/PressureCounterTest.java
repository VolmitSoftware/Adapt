package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Unarmed, third ability: Pressure Counter slows and weakens what Counter Guard strikes back. */
class PressureCounterTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "unarmed", SkillUnarmed.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aCounterPressesOneStepAtTheFirstLevel() {
    shield.ability(AbilitySlot.THIRD, 1, PressureCounter.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);

    shield.parry(attacker);

    assertThat(attacker.damageTaken()).isPositive();
    assertThat(attacker.effect(SLOWNESS).amplifier()).isZero();
    assertThat(attacker.hasEffect(WEAKNESS)).isTrue();
  }

  @Test
  void theTopLevelPressesOneStepPerStackUpToThree() {
    shield.ability(AbilitySlot.THIRD, 3, PressureCounter.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.stacks(5);

    shield.parry(attacker);

    assertThat(attacker.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  @Test
  void aParryWithoutStacksOrAPlainBlockPressesNothing() {
    shield.ability(AbilitySlot.THIRD, 3, PressureCounter.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.blocked(attacker, 3D);

    assertThat(attacker.hasEffect(SLOWNESS)).isFalse();
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
  }
}
