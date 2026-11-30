package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Golemancy, first ability: Iron Springboard vaults you off your golem. */
class IronSpringboardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingIntoYourGolemVaultsYouOff() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(0.5D, 1.5D, GolemCoreType.GUARDIAN);

      sprint();
    }

    assertThat(bench.player.velocity().y()).isCloseTo(AgilityHighJump.launchVelocity(2D), within(1.0E-9D));
    assertThat(bench.player.velocity().z()).isCloseTo(0.4D, within(1.0E-9D));
  }

  @Test
  void noGolemNoVault() {
    learn(3);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      sprint();
    }

    assertThat(bench.player.velocity().y()).isZero();
  }

  private void sprint() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.FIRST, level);
  }
}
