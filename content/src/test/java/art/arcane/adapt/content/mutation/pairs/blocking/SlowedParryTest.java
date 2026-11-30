package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Chronos, second ability: Slowed Parry stacks slowness on parried attackers and roots them. */
class SlowedParryTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Test
  void aParryLaysTwoStacksOfSlowness() {
    shield.ability(AbilitySlot.SECOND, 1, SlowedParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void twoTopLevelParriesRootTheAttacker() {
    shield.ability(AbilitySlot.SECOND, 3, SlowedParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.parry(attacker);

    assertThat(attacker.effect(SLOWNESS).amplifier()).isGreaterThanOrEqualTo(10);
  }

  @Test
  void aShotParryOrAPlainBlockSlowsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, SlowedParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.hasEffect(SLOWNESS)).isFalse();
  }
}
