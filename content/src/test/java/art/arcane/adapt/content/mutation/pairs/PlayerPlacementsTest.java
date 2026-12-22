package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerPlacementsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PlayerPlacements placements;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    placements = new PlayerPlacements("test-placements", 16);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void placedSinceKeepsOnlyLaterStandingBlocks() {
    BlockRef early = place(1, 0);
    long cut = nextMilli();
    BlockRef late = place(2, 0);
    BlockRef gone = place(3, 0);
    bench.world.set(3, Y, 0, "air");

    assertThat(placements.placedSince(bench.player, 0L)).containsExactly(early, late);
    assertThat(placements.placedSince(bench.player, cut)).containsExactly(late);

    bench.world.unloadChunk(0, 0);
    assertThat(placements.placedSince(bench.player, 0L)).isEmpty();
  }

  @Test
  void placedSinceByAgeKeepsOldEnoughBlocksNearTheCenter() {
    BlockRef near = place(1, 0);
    place(30, 0);

    BlockPos center = new BlockPos(0, Y, 0);
    assertThat(placements.placedSince(bench.player, bench.world, center, 4.0D, 0L)).containsExactly(near);
    assertThat(placements.placedSince(bench.player, bench.world, center, 4.0D, 60_000L)).isEmpty();
  }

  @Test
  void lastPlacedFromTracksTheHotbarSlot() {
    bench.player.inventory().setHeldSlot(2);
    place(1, 0);
    long first = AdaptApi.clock().millis();
    nextMilli();
    bench.player.inventory().setHeldSlot(5);
    place(2, 0);

    assertThat(placements.lastPlacedFrom(bench.player, 2)).isPositive().isLessThanOrEqualTo(first);
    assertThat(placements.lastPlacedFrom(bench.player, 5)).isGreaterThan(placements.lastPlacedFrom(bench.player, 2));
    assertThat(placements.lastPlacedFrom(bench.player, 7)).isZero();
  }

  @Test
  void timesAndSlotsSurviveARelog() {
    bench.player.inventory().setHeldSlot(4);
    BlockRef block = place(1, 0);
    long placed = placements.lastPlacedFrom(bench.player, 4);

    placements.forget(bench.player.uuid());

    assertThat(placements.lastPlacedFrom(bench.player, 4)).isEqualTo(placed);
    assertThat(placements.placedSince(bench.player, placed)).containsExactly(block);
  }

  private BlockRef place(int x, int z) {
    bench.world.set(x, Y, z, "stone");
    BlockRef block = bench.world.blockAt(x, Y, z);
    placements.record(bench.player, block);
    return block;
  }

  private static long nextMilli() {
    long now = AdaptApi.clock().millis();
    long next = now;
    while (next <= now) {
      Thread.onSpinWait();
      next = AdaptApi.clock().millis();
    }
    return next;
  }
}
