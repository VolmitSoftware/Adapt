package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Herbalism, third ability: Air Pockets gives back air for sea plants cut underwater. */
class AirPocketsTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void cuttingSeagrassUnderwaterGivesBackOneBubbleAtTheFirstLevel() {
    sea.ability(AbilitySlot.THIRD, 1, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(130);
  }

  @Test
  void theTopLevelGivesBackThreeBubblesForKelp() {
    sea.ability(AbilitySlot.THIRD, 3, AirPockets.class);
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("kelp_plant"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(190);
  }

  @Test
  void cuttingOnDryLandGivesNoAir() {
    sea.ability(AbilitySlot.THIRD, 3, AirPockets.class);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(100);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNoAir() {
    sea.mutateOnly();
    sea.inWater(true);
    sea.bench.player.setRemainingAir(100);

    sea.bench.breakBlock(plant("seagrass"));

    assertThat(sea.bench.player.remainingAir()).isEqualTo(100);
  }

  private BlockRef plant(String type) {
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of(type));
    return sea.bench.world.blockAt(pos);
  }
}
