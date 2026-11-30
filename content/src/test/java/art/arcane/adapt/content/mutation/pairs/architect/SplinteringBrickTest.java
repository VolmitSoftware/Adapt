package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Tragoul, third ability: Splintering Brick shares a brick hit with nearby hostiles. */
class SplinteringBrickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickHitSplintersIntoTheHostilesAround() {
    rig.learn(AbilitySlot.THIRD, 1, SplinteringBrick.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving target = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    FakeLiving near = rig.zombie(2.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(target);

    assertThat(near.damageTaken()).isGreaterThanOrEqualTo(1D);
  }

  @Test
  void withoutTheAbilityTheHitStaysOnItsTarget() {
    rig.brickbat(5, "stone", 5);
    FakeLiving target = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    FakeLiving near = rig.zombie(2.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(target);

    assertThat(near.damageTaken()).isZero();
  }
}
