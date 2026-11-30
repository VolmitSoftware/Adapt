package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkullBlastTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullBreaksTheStoneItHits() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBlast.class);
    BlockRef hit = wall("netherrack");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.WEST);

    assertThat(hit.isAir()).isTrue();
    assertThat(nether.bench.world.blockAt(new BlockPos(5, 52, 0)).isAir()).isFalse();
  }

  @Test
  void theTopLevelBlastsWider() {
    nether.learn(AbilitySlot.SECOND, 3, SkullBlast.class);
    BlockRef hit = wall("stone");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.WEST);

    assertThat(nether.bench.world.blockAt(new BlockPos(5, 52, 0)).isAir()).isTrue();
  }

  @Test
  void otherBlocksStay() {
    nether.learn(AbilitySlot.SECOND, 3, SkullBlast.class);
    BlockRef hit = wall("oak_planks");

    nether.hitBlock(nether.skull(hit.center(), Vec3.ZERO), hit, BlockFace.WEST);

    assertThat(hit.isAir()).isFalse();
  }

  private BlockRef wall(String type) {
    for (int x = 2; x <= 8; x++) {
      for (int y = 47; y <= 53; y++) {
        for (int z = -3; z <= 3; z++) {
          nether.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
        }
      }
    }
    return nether.bench.world.blockAt(new BlockPos(5, 50, 0));
  }
}
