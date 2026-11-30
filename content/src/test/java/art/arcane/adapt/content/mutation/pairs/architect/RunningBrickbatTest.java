package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Agility, second ability: Running Brickbat adds damage at Wind Up speed. */
class RunningBrickbatTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aThrowAtTopSpeedHitsHarder() {
    rig.learn(AbilitySlot.SECOND, 3, RunningBrickbat.class);
    rig.bench.upgrade("agility", Slipstream.class, 3);
    rig.brickbat(5, "stone", 5);
    rig.bench.player.setSprinting(true);
    rig.bench.player.setMovement(new Vec3(0.5D, 0D, 0D));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(3D);
  }

  @Test
  void aStandingThrowIsUnchanged() {
    rig.learn(AbilitySlot.SECOND, 3, RunningBrickbat.class);
    rig.bench.upgrade("agility", Slipstream.class, 3);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isPositive().isLessThan(3D);
  }
}
