package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RangedHeartseekerStatLinesTest {
  @TempDir
  Path data;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void thePageStatesTheMostTargetsAChainReaches() {
    StatLines lines = new StatLines();
    heartseeker().addStats(1, lines);

    assertThat(stripped(lines.lines().get(2))).isEqualTo("+ 8 Most extra targets from Arrow Piercing and Ricochet Bolt");
  }

  private static String stripped(String line) {
    return line.replaceAll("§.", "").replaceAll("<[^>]+>", "").trim();
  }

  private RangedHeartseeker heartseeker() {
    for (Adaptation<?> adaptation : AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("ranged").getAdaptations()) {
      if (adaptation instanceof RangedHeartseeker heartseeker) {
        return heartseeker;
      }
    }
    throw new AssertionError("No Heartseeker");
  }
}
