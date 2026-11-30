package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, second ability: Log Toss makes thrown logs hit harder. */
class LogTossTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aThrownLogHitsHarder() {
    rig.learn(AbilitySlot.SECOND, 3, LogToss.class);
    rig.brickbat(5, "oak_log", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(3D);
  }

  @Test
  void aThrownStoneIsUnchanged() {
    rig.learn(AbilitySlot.SECOND, 3, LogToss.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isLessThan(3D);
  }
}
