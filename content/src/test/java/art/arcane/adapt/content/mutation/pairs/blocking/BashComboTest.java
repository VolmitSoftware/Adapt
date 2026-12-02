package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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
  void sprintingNeverGrantsTheBashLunge() {
    List<String> calls = new ArrayList<>();
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef who, Id kernel, MotionTuning tuning) {
        calls.add("grant " + kernel);
      }

      @Override
      public void revoke(PlayerRef who, Id kernel) {
        calls.add("revoke " + kernel);
      }

      @Override
      public void charge(PlayerRef who, Id kernel, int charges, int cooldownTicks) {
        calls.add("charge " + kernel);
      }
    });
    try {
      shield.ability(AbilitySlot.SECOND, 3, BashCombo.class);
      shield.shield();

      shield.bench.adapt.post(new PlayerToggleSprintEvent(shield.bench.player, true));

      assertThat(calls).noneMatch((String call) -> call.endsWith(BlockingDeclarations.KERNEL_BASH.toString()));
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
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
