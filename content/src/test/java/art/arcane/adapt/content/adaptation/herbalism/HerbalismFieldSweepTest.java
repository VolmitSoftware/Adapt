package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class HerbalismFieldSweepTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final int LIMIT = 24576;

  @TempDir
  Path data;
  private TestAdapt adapt;
  private FakeWorld world;
  private Loc center;
  private FakeProbe probe;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    world = platform.world();
    center = new Loc(world, 1.5D, 61.5D, 1.5D);
    probe = new FakeProbe(world, (BlockStateRef block) -> block.type().equals(WHEAT));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aFieldWithoutCropsAsksEachSectionOnceAndReadsNoBlock() {
    for (int x = -16; x <= 18; x++) {
      for (int z = -16; z <= 18; z++) {
        world.set(x, 60, z, "stone");
      }
    }

    assertThat(sweep(17D)).isEmpty();

    assertThat(probe.tested).isZero();
    assertThat(probe.asked).doesNotHaveDuplicates().hasSizeLessThanOrEqualTo(27);
  }

  @Test
  void aFarmReadsOnlyItsCropsInTheOldOrder() {
    for (int x = -20; x <= 20; x += 2) {
      for (int z = -20; z <= 20; z += 3) {
        wheat(x, 61, z);
        wheat(x, 66, z);
      }
    }
    List<BlockPos> expected = everyPosition(17D, LIMIT).stream()
        .filter((BlockPos at) -> world.blockAt(at).type().equals(WHEAT)).toList();

    assertThat(sweep(17D)).isNotEmpty().containsExactlyElementsOf(expected);
    assertThat(probe.tested).isLessThan(20479);
  }

  @Test
  void skippedPositionsStillCountTowardTheLimit() {
    List<BlockPos> positions = everyPosition(21D, LIMIT + 1);
    BlockPos last = positions.get(LIMIT - 1);
    BlockPos beyond = positions.get(LIMIT);
    wheat(last.x(), last.y(), last.z());
    wheat(beyond.x(), beyond.y(), beyond.z());

    assertThat(sweep(21D)).containsExactly(last);
  }

  @Test
  void aCropAnotherPluginAddsDuringTheSweepIsSeenInASectionThatHadNone() {
    BlockPos first = new BlockPos(-10, 61, 1);
    BlockPos added = new BlockPos(-9, 70, 1);
    wheat(first.x(), first.y(), first.z());
    List<BlockPos> visited = new ArrayList<>();

    HerbalismField.sweep(world, center, 17D, LIMIT, probe, () -> false, (BlockRef block) -> {
      visited.add(block.pos());
      wheat(added.x(), added.y(), added.z());
      return true;
    });

    assertThat(visited).containsExactly(first, added);
  }

  @Test
  void chunksOfAnotherRegionAndUnloadedChunksAreNeverAsked() {
    wheat(-1, 61, 1);
    wheat(1, 61, 17);
    wheat(2, 61, 2);
    world.unloadChunk(0, 1);
    AdaptScheduler regions = mock(AdaptScheduler.class);
    when(regions.isRegionized()).thenReturn(true);
    when(regions.owns(any(), anyInt(), anyInt())).thenAnswer(call -> (int) call.getArgument(1) >= 0);

    try (MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS)) {
      api.when(AdaptApi::scheduler).thenReturn(regions);
      assertThat(sweep(17D)).containsExactly(new BlockPos(2, 61, 2));
    }

    assertThat(probe.asked).isNotEmpty().noneMatch((BlockPos section) -> section.x() < 0
        || section.x() == 0 && section.z() == 1);
  }

  @Test
  void aSweepStopsAtTheFirstCropOnceBothPhasesAreDone() {
    wheat(-5, 61, 1);
    wheat(4, 61, 1);
    List<BlockPos> visited = new ArrayList<>();

    int reads = HerbalismField.sweep(world, center, 17D, LIMIT, probe, () -> !visited.isEmpty(), (BlockRef block) -> {
      visited.add(block.pos());
      return false;
    });

    assertThat(reads).isEqualTo(1);
    assertThat(visited).containsExactly(new BlockPos(-5, 61, 1));
  }

  private List<BlockPos> sweep(double radius) {
    List<BlockPos> visited = new ArrayList<>();
    int reads = HerbalismField.sweep(world, center, radius, LIMIT, probe, () -> false, (BlockRef block) -> {
      visited.add(block.pos());
      return false;
    });
    assertThat(reads).isEqualTo(visited.size());
    return visited;
  }

  private List<BlockPos> everyPosition(double radius, int limit) {
    List<BlockPos> positions = new ArrayList<>();
    HerbalismField.scan(world, center, radius, limit, (BlockRef block) -> positions.add(block.pos()));
    return positions;
  }

  private void wheat(int x, int y, int z) {
    world.set(new BlockPos(x, y, z), FakeBlockState.of("wheat").with("age", "7"));
  }
}
