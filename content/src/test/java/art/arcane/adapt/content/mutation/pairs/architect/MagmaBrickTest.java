package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Nether, second ability: Magma Brick sets its target alight. */
class MagmaBrickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aThrownMagmaBlockSetsItsTargetAlight() {
    rig.learn(AbilitySlot.SECOND, 1, MagmaBrick.class);
    rig.brickbat(5, "magma_block", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(40);
  }

  @Test
  void aThrownStoneLightsNothing() {
    rig.learn(AbilitySlot.SECOND, 3, MagmaBrick.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.fireTicks()).isZero();
  }
}
