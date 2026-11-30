package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.SkillSeaborne;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Seaborne, first ability: Dry Caisson pumps out closed-in water. */
class DryCaissonTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void closedInWaterIsFoundUpToTheLevel() {
    for (int y = 0; y < 2; y++) {
      rig.block(10, 40 + y, 10, "water");
    }
    rig.block(10, 39, 10, "stone");
    rig.block(10, 42, 10, "stone");

    assertThat(DryCaisson.enclosedWater(rig.bench.world.blockAt(10, 40, 10), 24)).hasSize(2);
    assertThat(DryCaisson.enclosedWater(rig.bench.world.blockAt(10, 40, 10), 1)).isEmpty();
  }

  @Test
  void dryGroundHasNothingToPump() {
    assertThat(DryCaisson.enclosedWater(rig.bench.world.blockAt(10, 40, 10), 24)).isEmpty();
  }
}
