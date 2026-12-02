package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Blocking, second ability: Mushroom Wall grows a short-lived wall in front of you. */
class MushroomWallTest {
  private static final Id WALL = Id.minecraft("red_mushroom_block");
  private static final Id BROWN_WALL = Id.minecraft("brown_mushroom_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("red_mushroom"), 4));
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShieldedBloomGrowsAWallThatFallsAway() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 1);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);

    BlockPlaceEvent place = place();

    assertThat(place.isCancelled()).isTrue();
    assertThat(wallBlocks()).isEqualTo(6);
    bench.advance(201);
    assertThat(wallBlocks()).isZero();
  }

  @Test
  void theTopLevelWallIsWider() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);

    place();

    assertThat(wallBlocks()).isEqualTo(10);
  }

  @Test
  void aBrownMushroomGrowsABrownWall() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);
    bench.player.holding(new FakeItem(Id.minecraft("brown_mushroom"), 4));

    place();

    assertThat(wallBlocks(BROWN_WALL)).isEqualTo(10);
    assertThat(wallBlocks()).isZero();
  }

  @Test
  void theWallCannotBeMinedForItsBlocks() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);
    place();

    BlockRef wallBlock = firstWallBlock();
    assertThat(wallBlock).isNotNull();
    BlockBreakEvent mined = bench.breakBlock(wallBlock);

    assertThat(mined.isCancelled()).isTrue();
    assertThat(wallBlock.type()).isEqualTo(WALL);
    assertThat(bench.count(WALL)).isZero();
  }

  @Test
  void aWallBlockOnlyTheJournalRemembersIsClearedWhenItsChunkLoads() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);
    BlockRef leftover = bench.world.blockAt(3, 61, 2);
    leftover.setType(BROWN_WALL, false);
    int encoded = ((61 - bench.world.minHeight()) << 8) | (2 << 4) | 3;
    bench.world.chunkData(0, 0).set(DataKey.adapt("herbalism-mushroom-wall", DataCodecs.INT_ARRAY), new int[]{encoded});

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(leftover.type().isAir()).isTrue();
  }

  @Test
  void aWallLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);
    place();
    assertThat(wallBlocks()).isEqualTo(10);

    for (int chunkX = -1; chunkX <= 0; chunkX++) {
      for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
        bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(chunkX, chunkZ), ChunkEvent.Phase.LOAD, false));
      }
    }
    bench.advance(2);

    assertThat(wallBlocks()).isZero();
  }

  @Test
  void withoutAShieldTheMushroomIsPlacedAsUsual() {
    bench.ability("herbalism", "blocking", AbilitySlot.SECOND, 3);
    HerbalismG1Fixtures.parent(bench, "herbalism", HerbalismSporeBloom.class, 1);
    bench.player.inventory().setOffHand(FakeItem.empty());

    assertThat(place().isCancelled()).isFalse();
    assertThat(wallBlocks()).isZero();
  }

  private BlockPlaceEvent place() {
    BlockRef spot = bench.world.blockAt(5, 61, 5);
    return bench.adapt.post(new BlockPlaceEvent(bench.player, spot, FakeBlockState.of("air"), spot.relative(0, -1, 0),
        bench.player.inventory().mainHand(), Hand.MAIN_HAND));
  }

  private BlockRef firstWallBlock() {
    for (int x = -4; x <= 4; x++) {
      for (int z = -1; z <= 4; z++) {
        for (int y = 61; y <= 62; y++) {
          if (bench.world.blockAt(x, y, z).type().equals(WALL)) {
            return bench.world.blockAt(x, y, z);
          }
        }
      }
    }
    return null;
  }

  private int wallBlocks() {
    return wallBlocks(WALL);
  }

  private int wallBlocks(Id wall) {
    int count = 0;
    for (int x = -4; x <= 4; x++) {
      for (int z = -1; z <= 4; z++) {
        for (int y = 61; y <= 62; y++) {
          count += bench.world.blockAt(x, y, z).type().equals(wall) ? 1 : 0;
        }
      }
    }
    return count;
  }
}
