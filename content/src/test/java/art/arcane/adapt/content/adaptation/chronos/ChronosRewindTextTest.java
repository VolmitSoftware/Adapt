package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rewind's text matches how it rewinds: a marked moment, or a run back along the path where motion kernels run. */
class ChronosRewindTextTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MotionPort.class);
    bench.close();
  }

  @Test
  void withoutMotionKernelsItTellsYouToMarkAMoment() {
    ChronosRewind rewind = rewind();

    assertThat(rewind.getUsage()).contains("mark");
    assertThat(rewind.getDescription()).contains("Mark a moment");
  }

  @Test
  void withMotionKernelsItTellsYouItRunsBackAlongYourPath() {
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    ChronosRewind rewind = rewind();

    assertThat(rewind.getUsage()).doesNotContain("mark").contains("run back");
    assertThat(rewind.getDescription()).doesNotContain("Mark a moment").contains("path");
  }

  private ChronosRewind rewind() {
    return (ChronosRewind) bench.registry.getAdaptation(ChronosRewind.ID);
  }
}
