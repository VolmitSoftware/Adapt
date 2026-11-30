package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Stealth, third ability: Thrown Distraction lures mobs to a landed brick. */
class ThrownDistractionTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickOnTheGroundDrawsNearbyHostiles() {
    rig.learn(AbilitySlot.THIRD, 1, ThrownDistraction.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving target = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    RigMob idle = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 2.5D, SignatureBench.Y, 3.5D)));
    idle.trait(EntityTrait.ENEMY);

    rig.throwAtGround(target);

    assertThat(idle.pathedTo()).isNotNull();
  }

  @Test
  void aHitOnACreatureMakesNoLure() {
    rig.learn(AbilitySlot.THIRD, 3, ThrownDistraction.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving target = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    RigMob idle = rig.bench.world.add(new RigMob(Id.minecraft("zombie"), new Loc(rig.bench.world, 2.5D, SignatureBench.Y, 3.5D)));
    idle.trait(EntityTrait.ENEMY);

    rig.throwAt(target);

    assertThat(idle.pathedTo()).isNull();
  }
}
