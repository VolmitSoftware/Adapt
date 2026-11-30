package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Hunter, third ability: Stoning the Quarry marks brick-wounded prey. */
class StoningTheQuarryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickHitMarksThePreyWithBloodTrail() {
    rig.learn(AbilitySlot.THIRD, 1, StoningTheQuarry.class);
    rig.bench.upgrade("hunter", StalkersTrail.class, 3);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isTrue();
  }

  @Test
  void withoutTheHunterParentsNothingHappens() {
    rig.learn(AbilitySlot.THIRD, 3, StoningTheQuarry.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isFalse();
  }
}
