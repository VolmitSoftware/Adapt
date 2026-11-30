package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Chronos, second ability: Echo Dash repeats an Air Dash a moment later. */
class EchoDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashEchoesAtAShareOfItsSpeedAfterTheDelay() {
    learn(1);
    assertThat(bench.handler("agility", "chronos", AbilitySlot.SECOND, EchoDash.class)).isNotNull();
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);
    double dash = bench.player.velocity().withY(0D).length();
    assertThat(dash).isGreaterThan(0.5D);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(12);

    assertThat(bench.player.velocity().z()).isCloseTo(dash * 0.4D, within(1.0E-6D));
  }

  @Test
  void theTopLevelEchoesStrongerAndSooner() {
    learn(3);
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);
    double dash = bench.player.velocity().withY(0D).length();
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(8);

    assertThat(bench.player.velocity().z()).isCloseTo(dash * 0.7D, within(1.0E-6D));
  }

  @Test
  void aClickWithoutADashDoesNotEcho() {
    learn(1);
    bench.player.setOnGround(false);

    AgilityParents.leftClickAir(bench);
    bench.advance(12);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
