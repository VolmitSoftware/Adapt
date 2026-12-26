package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Gravity Shift turns the player's body as well as their fall, so it is offered only where gravity frames exist. */
class ArchitectGravityShiftPlatformTest {
  @TempDir
  Path data;

  @Test
  void isLeftOutWithoutGravityFrames() {
    try (TestAdapt adapt = architect(FakeGameContent.v1_21_1())) {
      SkillRegistry skills = AdaptCore.get().getAdaptServer().getSkillRegistry();

      assertThat(skills.getAdaptation(ArchitectGravityShift.ID)).isNull();
      assertThat(skills.getAdaptation(ArchitectFoundation.ID)).isNotNull();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void isOfferedWithGravityFrames() {
    try (TestAdapt adapt = architect(FakeGameContent.v26_3())) {
      assertThat(AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(ArchitectGravityShift.ID))
          .isInstanceOf(ArchitectGravityShift.class);
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  private TestAdapt architect(FakeGameContent game) {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.host().runGame(game);
    return TestAdapt.start(platform, List.of(SkillArchitect.class));
  }
}
