package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BlastingSkullTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullHittingTheGroundBlastsAPocketIntoYourInventory() {
    nether.learn(AbilitySlot.FIRST, 1, BlastingSkull.class);
    BlockRef hit = ground("netherrack");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.UP);

    assertThat(hit.isAir()).isTrue();
    assertThat(nether.bench.world.blockAt(new BlockPos(6, 50, 1)).isAir()).isTrue();
    assertThat(nether.bench.world.blockAt(new BlockPos(5, 49, 0)).isAir()).isFalse();
  }

  @Test
  void theTopLevelDigsThreeDeep() {
    nether.learn(AbilitySlot.FIRST, 3, BlastingSkull.class);
    BlockRef hit = ground("dirt");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.UP);

    assertThat(nether.bench.world.blockAt(new BlockPos(5, 48, 0)).isAir()).isTrue();
  }

  @Test
  void hardStoneStays() {
    nether.learn(AbilitySlot.FIRST, 3, BlastingSkull.class);
    BlockRef hit = ground("obsidian");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.UP);

    assertThat(hit.isAir()).isFalse();
  }

  private BlockRef ground(String type) {
    for (int x = 3; x <= 7; x++) {
      for (int y = 46; y <= 50; y++) {
        for (int z = -2; z <= 2; z++) {
          nether.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
        }
      }
    }
    return nether.bench.world.blockAt(new BlockPos(5, 50, 0));
  }
}
