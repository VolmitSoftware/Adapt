package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Tidecaller lists only the triggers that surge on this server. */
class SeaborneTidecallerTriggerLoreTest {
  @TempDir
  Path data;

  private TestAdapt adapt;

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MotionPort.class);
    if (adapt != null) {
      adapt.close();
    }
  }

  @Test
  void whereTheClientPredictsMotionTheSwingTriggerIsNotListed() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillSeaborne.class));
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    SeaborneTidecaller tide = (SeaborneTidecaller) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(SeaborneTidecaller.ID);
    StatLines stats = new StatLines();

    tide.addStats(1, stats);

    assertThat(String.join("\n", stats.lines())).doesNotContain("Swing").contains("Sneak");
  }
}
