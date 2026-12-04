package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.item.ChalkWandItem.Point;
import java.util.List;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Excavation, third ability: Survey Chalk finds ore along a guide. */
class SurveyChalkTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void oreBesideTheGuideIsFound() {
    SurveyChalk survey = rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class);
    BlockRef ore = rig.block(1, 40, 1, "iron_ore");

    assertThat(survey.ores(rig.bench.world, List.of(new Point(0, 40, 0)), 1, 8)).containsExactly(ore);
  }

  @Test
  void widerLevelsSearchFartherFromTheLine() {
    SurveyChalk survey = rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class);
    rig.block(2, 40, 0, "iron_ore");
    List<Point> guide = List.of(new Point(0, 40, 0));

    assertThat(survey.ores(rig.bench.world, guide, 1, 8)).isEmpty();
    assertThat(survey.ores(rig.bench.world, guide, 2, 8)).hasSize(1);
  }

  @Test
  void itNamesChalkLineAsItsRequirement() {
    assertThat(rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class).getRequired()).containsExactly(ArchitectChalkLine.ID);
  }
}
