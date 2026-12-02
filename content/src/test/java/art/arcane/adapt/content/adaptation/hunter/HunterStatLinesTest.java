package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HunterStatLinesTest {
  @TempDir
  Path data;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void theHungerLineShowsTheHungerLevelAHitApplies() {
    for (Class<? extends Adaptation<?>> type : List.of(HunterInvis.class, HunterJumpBoost.class, HunterLuck.class,
        HunterRegen.class, HunterResistance.class, HunterSpeed.class, HunterStrength.class)) {
      assertThat(stripped(lines(type, 1).get(2))).as(type.getSimpleName()).startsWith("- 10 ");
      assertThat(stripped(lines(type, 5).get(2))).as(type.getSimpleName()).startsWith("- 6 ");
    }
  }

  @Test
  void resistanceShowsTheLevelItApplies() {
    assertThat(stripped(lines(HunterResistance.class, 1).get(1))).startsWith("+ 1 ");
    assertThat(stripped(lines(HunterResistance.class, 5).get(1))).startsWith("+ 4 ");
  }

  @Test
  void vanishingStepListsThePoisonPenaltyOnce() {
    String penalty = Text.key("adapt.hunter.penalty.lore1").resolve();
    assertThat(lines(HunterInvis.class, 3).stream().filter((String line) -> line.contains(penalty))).hasSize(1);
  }

  private List<String> lines(Class<? extends Adaptation<?>> type, int level) {
    StatLines lines = new StatLines();
    adaptation(type).addStats(level, lines);
    return lines.lines();
  }

  private static String stripped(String line) {
    return line.replaceAll("§.", "").replaceAll("<[^>]+>", "").trim();
  }

  private Adaptation<?> adaptation(Class<? extends Adaptation<?>> type) {
    for (Adaptation<?> adaptation : AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
