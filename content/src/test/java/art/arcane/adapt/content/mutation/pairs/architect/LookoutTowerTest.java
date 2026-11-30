package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, second ability: Lookout Tower lights up hostiles from a scaffold column. */
class LookoutTowerTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void atopATallScaffoldColumnHostilesAllAroundLightUp() {
    LookoutTower tower = rig.learn(AbilitySlot.SECOND, 3, LookoutTower.class);
    rig.bench.upgrade("discovery", Omniscience.class, 3);
    for (int y = 1; y <= 8; y++) {
      rig.block(0, SignatureBench.Y - y, 0, "scaffolding");
    }
    FakeLiving behind = rig.zombie(0.5D, SignatureBench.Y, -20.5D);

    tower.onTick();
    rig.bench.advance(2);

    assertThat(behind.hasEffect(Id.minecraft("glowing"))).isTrue();
  }

  @Test
  void aShortColumnSeesNothingExtra() {
    LookoutTower tower = rig.learn(AbilitySlot.SECOND, 1, LookoutTower.class);
    rig.bench.upgrade("discovery", Omniscience.class, 3);
    for (int y = 1; y <= 8; y++) {
      rig.block(0, SignatureBench.Y - y, 0, "scaffolding");
    }
    FakeLiving behind = rig.zombie(0.5D, SignatureBench.Y, -20.5D);

    tower.onTick();
    rig.bench.advance(2);

    assertThat(behind.hasEffect(Id.minecraft("glowing"))).isFalse();
  }
}
