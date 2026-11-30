package art.arcane.adapt.content.mutation.pairs.agility;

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

/** Agility leading Golemancy, third ability: Golem Catch lands you on your golem unhurt. */
class GolemCatchTest {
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
  void landingOnYourGolemCostsYouNothing() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(0.5D, 0.5D, GolemCoreType.GUARDIAN);
      golem.moveTo(golem.location().add(0D, -1.8D, 0D));

      assertThat(AgilityParents.fall(bench, 8F).isCancelled()).isTrue();

      assertThat(golem.damageTaken()).isCloseTo(1.5D, within(1.0E-9D));
    }
  }

  @Test
  void fallingThroughYourGolemToTheFloorIsCaught() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(0.5D, 0.5D, GolemCoreType.GUARDIAN);

      assertThat(AgilityParents.fall(bench, 8F).isCancelled()).as("players pass through mobs and land at the golem's feet")
          .isTrue();
    }
  }

  @Test
  void landingBesideYourGolemStillHurts() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      golems.golem(2.5D, 0.5D, GolemCoreType.GUARDIAN);

      assertThat(AgilityParents.fall(bench, 8F).isCancelled()).isFalse();
    }
  }

  @Test
  void aFallTooLongForTheLevelStillHurts() {
    learn(1);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob golem = golems.golem(0.5D, 0.5D, GolemCoreType.GUARDIAN);
      golem.moveTo(golem.location().add(0D, -1.8D, 0D));

      assertThat(AgilityParents.fall(bench, 15F).isCancelled()).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.THIRD, level);
  }
}
