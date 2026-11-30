package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The placement log the architect abilities keep for themselves. */
class PlacedBlocksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPlacementBelongsToItsPlacerUntilTheBlockChanges() {
    PlacedBlocks log = new PlacedBlocks(8);
    BlockRef block = stone(0, 70, 0);

    log.record(bench.player, block);

    assertThat(log.placedBy(block, bench.player.uuid(), 1000L)).isTrue();
    assertThat(log.placedBy(block, UUID.randomUUID())).isFalse();
    bench.world.set(new BlockPos(0, 70, 0), FakeBlockState.of("dirt"));
    assertThat(log.placedBy(block, bench.player.uuid())).isFalse();
  }

  @Test
  void eachPlayerKeepsOnlyTheNewestPlacements() {
    PlacedBlocks log = new PlacedBlocks(2);
    BlockRef first = stone(0, 70, 0);
    BlockRef second = stone(1, 70, 0);
    BlockRef third = stone(2, 70, 0);

    log.record(bench.player, first);
    log.record(bench.player, second);
    log.record(bench.player, third);

    assertThat(log.placedBy(first, bench.player.uuid())).isFalse();
    assertThat(log.recent(bench.player.uuid(), 60_000L)).containsExactly(third, second);
  }

  @Test
  void connectedPlacementsFollowTouchingBlocksOfTheSameType() {
    PlacedBlocks log = new PlacedBlocks(16);
    BlockRef start = stone(0, 70, 0);
    BlockRef next = stone(1, 70, 0);
    BlockRef beyond = stone(2, 70, 0);
    BlockRef apart = stone(5, 70, 0);
    for (BlockRef block : List.of(start, next, beyond, apart)) {
      log.record(bench.player, block);
    }

    assertThat(log.connected(start, bench.player.uuid(), 60_000L, 8)).containsExactly(next, beyond);
    assertThat(log.connected(start, bench.player.uuid(), 60_000L, 1)).containsExactly(next);
  }

  private BlockRef stone(int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
    return bench.world.blockAt(x, y, z);
  }
}
