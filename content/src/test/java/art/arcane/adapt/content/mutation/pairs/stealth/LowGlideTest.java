package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Kinetics, first ability: Low Glide keeps a crouch out of a sprint sliding. */
class LowGlideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCrouchOutOfASprintKeepsThreeQuartersOfTheSpeedAtTheFirstLevel() {
    bench.ability("stealth", "kinetics", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "kinetics", AbilitySlot.FIRST, LowGlide.class)).isNotNull();

    crouchOutOfSprint();

    assertThat(bench.player.velocity().x()).isCloseTo(0.3D, within(1.0E-9D));
    assertThat(PairTests.veiled(bench)).as("hidden only from level 2").isFalse();
  }

  @Test
  void theTopLevelKeepsAllOfItAndHidesTheSlide() {
    bench.ability("stealth", "kinetics", AbilitySlot.FIRST, 3);

    crouchOutOfSprint();

    assertThat(bench.player.velocity().x()).isCloseTo(0.4D, within(1.0E-9D));
    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void aCrouchWithoutASprintDoesNothing() {
    bench.ability("stealth", "kinetics", AbilitySlot.FIRST, 3);
    bench.player.setVelocity(new Vec3(0D, 0D, 0D));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.velocity().x()).isZero();
  }

  private void crouchOutOfSprint() {
    bench.player.setSprinting(true);
    PairTests.move(bench, 0.4D);
    bench.player.setSprinting(false);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }
}
