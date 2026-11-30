package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Unarmed, second ability: Bash Combo opens a combo for the punches after a bare-hand bash. */
class BashComboTest {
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
  void theFirstPunchAfterABashStartsAtTwoStacks() {
    shield.ability(AbilitySlot.SECOND, 1, BashCombo.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    assertThat(shield.bench.kit.hit(shield.bench.player, target, 2D, false).damage()).isCloseTo(3.2D, within(0.001D));
    assertThat(shield.bench.kit.hit(shield.bench.player, target, 2D, false).damage()).isCloseTo(3.8D, within(0.001D));
  }

  @Test
  void theTopLevelStartsAtFour() {
    shield.ability(AbilitySlot.SECOND, 3, BashCombo.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    assertThat(shield.bench.kit.hit(shield.bench.player, target, 2D, false).damage()).isCloseTo(4.4D, within(0.001D));
  }

  @Test
  void otherCreaturesGainNothing() {
    shield.ability(AbilitySlot.SECOND, 3, BashCombo.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving other = shield.zombie(3.5D, 2D);
    shield.bash(target, 4D);

    assertThat(shield.bench.kit.hit(shield.bench.player, other, 2D, false).damage()).isCloseTo(2D, within(0.001D));
  }
}
