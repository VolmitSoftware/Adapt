package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The plant nearest a spot that bees can rise from: flowers, crops, grass and leaves, or open grass and moss. */
class HerbalismPlantNearTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void openGrassUnderfootCounts() {
    bench.world.set(2, Y - 1, 0, "grass_block");

    BlockRef plant = HerbalismParts.plantNear(bench.player.location(), 3D, bench.player);

    assertThat(plant).isNotNull();
    assertThat(plant.type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void theNearestPlantIsTaken() {
    bench.world.set(3, Y, 0, "poppy");
    bench.world.set(1, Y, 0, "short_grass");

    BlockRef plant = HerbalismParts.plantNear(bench.player.location(), 3D, bench.player);

    assertThat(plant).isNotNull();
    assertThat(plant.type()).isEqualTo(Id.minecraft("short_grass"));
  }

  @Test
  void coveredGrassAndBareStoneGiveNothing() {
    bench.world.set(2, Y - 1, 0, "grass_block");
    bench.world.set(2, Y, 0, "stone");

    assertThat(HerbalismParts.plantNear(bench.player.location(), 3D, bench.player)).isNull();
  }

  @Test
  void aPlantOutOfReachGivesNothing() {
    bench.world.set(4, Y, 4, "poppy");

    assertThat(HerbalismParts.plantNear(bench.player.location(), 3D, bench.player)).isNull();
  }
}
