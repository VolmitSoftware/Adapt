package art.arcane.adapt.content.fx;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GearRigsAudienceTest {
  @Test
  void aLookNoClientDrawsIsForEveryone() {
    assertThat(GearRigs.audience(false)).isSameAs(GearRigs.EVERYONE);
  }

  @Test
  void aLookDrawnFromACueIsForTheRest() {
    assertThat(GearRigs.audience(true)).isSameAs(GearRigs.FALLBACK);
  }

  @Test
  void onAModServerDisplaysStayAFallback(@TempDir Path data) {
    try (TestAdapt adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillTragOul.class))) {
      AdaptPorts.install(DeclaredContent.class, new DeclaredContent() {
        @Override
        public boolean registered() {
          return true;
        }
      });

      assertThat(GearRigs.audience(false)).isSameAs(GearRigs.FALLBACK);
    }
  }
}
