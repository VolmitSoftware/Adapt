package art.arcane.adapt.engine.batch;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Drain and flood steps, queued batches, the paid flag and the placed hook of the public build batches. */
class BuildBatchFluidTest {
  private static final Id WATER = Id.minecraft("water");
  private static final Id STONE = Id.minecraft("stone");
  private static final String OWNER = "adapt:architect/upgrade/master_builder";
  private static final int Y = 61;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Mason", 0.5D, Y, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void drainClearsWaterAndDriesWaterloggedBlocksThenUndoPutsTheSourceBack() {
    BlockRef source = block(2);
    BlockRef flowing = block(3);
    BlockRef stairs = block(4);
    platform.world().set(source.pos(), FakeBlockState.of("water"));
    platform.world().set(flowing.pos(), new FakeBlockState(WATER, Map.of("level", "3")));
    platform.world().set(stairs.pos(), new FakeBlockState(Id.minecraft("oak_stairs"), Map.of("waterlogged", "true")));
    AtomicReference<art.arcane.adapt.api.world.BuildResult> result = new AtomicReference<>();

    assertThat(art.arcane.adapt.api.world.BuildBatches.start(api().drain(source).drain(flowing).drain(stairs)
        .undoable(1).pace(8).onDone(result::set).build())).isTrue();
    platform.scheduler().advance(2);

    assertThat(result.get().broken()).isEqualTo(3);
    assertThat(source.isAir()).isTrue();
    assertThat(flowing.isAir()).isTrue();
    assertThat(stairs.type()).isEqualTo(Id.minecraft("oak_stairs"));
    assertThat(stairs.state().property("waterlogged")).isEqualTo("false");

    AtomicReference<art.arcane.adapt.api.world.BuildResult> undone = new AtomicReference<>();
    assertThat(art.arcane.adapt.api.world.BuildBatches.undo(player, Set.of(Id.parse(OWNER)), 60_000L, 8, 0L,
        undone::set)).isTrue();
    platform.scheduler().advance(2);

    assertThat(undone.get().undone()).isEqualTo(1);
    assertThat(source.type()).isEqualTo(WATER);
    assertThat(flowing.isAir()).isTrue();
    assertThat(stairs.type()).isEqualTo(Id.minecraft("oak_stairs"));
  }

  @Test
  void floodNeedsAWaterBucketAndNeverUsesItUp() {
    BlockRef cell = block(2);
    AtomicReference<art.arcane.adapt.api.world.BuildResult> refused = new AtomicReference<>();
    art.arcane.adapt.api.world.BuildBatches.start(api().flood(cell).onDone(refused::set).build());
    platform.scheduler().advance(2);
    assertThat(refused.get().stop()).isEqualTo(art.arcane.adapt.api.world.BuildResult.Stop.NO_ITEMS);
    assertThat(cell.isAir()).isTrue();

    player.inventory().setItem(20, new FakeItem(Id.minecraft("water_bucket"), 1));
    AtomicReference<art.arcane.adapt.api.world.BuildResult> flooded = new AtomicReference<>();
    art.arcane.adapt.api.world.BuildBatches.start(api().flood(cell).onDone(flooded::set).build());
    platform.scheduler().advance(2);

    assertThat(flooded.get().placed()).isEqualTo(1);
    assertThat(cell.type()).isEqualTo(WATER);
    assertThat(player.inventory().item(20).type()).isEqualTo(Id.minecraft("water_bucket"));
  }

  @Test
  void floodUndoTakesTheWaterAway() {
    BlockRef cell = block(2);
    player.inventory().setItem(20, new FakeItem(Id.minecraft("water_bucket"), 1));
    art.arcane.adapt.api.world.BuildBatches.start(api().flood(cell).undoable(1).build());
    platform.scheduler().advance(2);
    assertThat(cell.type()).isEqualTo(WATER);

    art.arcane.adapt.api.world.BuildBatches.undo(player, Set.of(Id.parse(OWNER)), 60_000L, 8, 0L,
        (art.arcane.adapt.api.world.BuildResult ignored) -> {
        });
    platform.scheduler().advance(2);

    assertThat(cell.isAir()).isTrue();
  }

  @Test
  void floodSkipsWhereWaterBoilsAwayAndRefusedCells() {
    player.inventory().setItem(20, new FakeItem(Id.minecraft("water_bucket"), 1));
    platform.protection().deny(true);
    AtomicReference<art.arcane.adapt.api.world.BuildResult> result = new AtomicReference<>();

    art.arcane.adapt.api.world.BuildBatches.start(api().flood(block(2)).onDone(result::set).build());
    platform.scheduler().advance(2);

    assertThat(result.get().skipped()).isEqualTo(1);
    assertThat(result.get().stop()).isEqualTo(art.arcane.adapt.api.world.BuildResult.Stop.DONE);
    assertThat(block(2).isAir()).isTrue();

    platform.protection().deny(false);
    platform.world().environment(Environment.NETHER, 0L);
    art.arcane.adapt.api.world.BuildBatches.start(api().flood(block(3)).build());
    platform.scheduler().advance(2);
    assertThat(block(3).isAir()).isTrue();
  }

  @Test
  void startAfterRunsBehindTheRunningBatchInOrder() {
    player.holding(new FakeItem(STONE, 8));
    List<String> order = new ArrayList<>();
    art.arcane.adapt.api.world.BuildBatch first = api().place(block(2), FakeBlockState.of("stone"))
        .place(block(3), FakeBlockState.of("stone")).pace(1).onDone((art.arcane.adapt.api.world.BuildResult r) -> order.add("first"))
        .build();
    art.arcane.adapt.api.world.BuildBatch second = api().place(block(4), FakeBlockState.of("stone"))
        .onDone((art.arcane.adapt.api.world.BuildResult r) -> order.add("second")).build();

    assertThat(art.arcane.adapt.api.world.BuildBatches.start(first)).isTrue();
    assertThat(art.arcane.adapt.api.world.BuildBatches.start(second)).isFalse();
    assertThat(art.arcane.adapt.api.world.BuildBatches.startAfter(player, second)).isTrue();
    platform.scheduler().advance(1);
    assertThat(block(4).isAir()).isTrue();
    platform.scheduler().advance(4);

    assertThat(order).containsExactly("first", "second");
    assertThat(block(4).type()).isEqualTo(STONE);
  }

  @Test
  void aCancelledRunDropsTheQueueBehindIt() {
    player.holding(new FakeItem(STONE, 8));
    AtomicReference<art.arcane.adapt.api.world.BuildResult> dropped = new AtomicReference<>();
    art.arcane.adapt.api.world.BuildBatches.start(api().place(block(2), FakeBlockState.of("stone"))
        .place(block(3), FakeBlockState.of("stone")).pace(1).build());
    art.arcane.adapt.api.world.BuildBatches.startAfter(player,
        api().place(block(4), FakeBlockState.of("stone")).onDone(dropped::set).build());

    art.arcane.adapt.api.world.BuildBatches.cancel(player);
    platform.scheduler().advance(4);

    assertThat(dropped.get().stop()).isEqualTo(art.arcane.adapt.api.world.BuildResult.Stop.CANCELLED);
    assertThat(block(4).isAir()).isTrue();
  }

  @Test
  void onPlacedHearsTheBatchWithItsPaidFlag() {
    player.holding(new FakeItem(STONE, 8));
    List<Boolean> paid = new ArrayList<>();
    List<BlockRef> blocks = new ArrayList<>();
    Subscription subscription = art.arcane.adapt.api.world.BuildBatches.onPlaced(
        (art.arcane.adapt.api.world.BuildBatch batch, art.arcane.adapt.api.world.BuildResult result) -> {
          paid.add(batch.paid());
          blocks.addAll(result.blocks());
        });
    try {
      art.arcane.adapt.api.world.BuildBatches.start(api().place(block(2), FakeBlockState.of("stone")).build());
      platform.scheduler().advance(2);
      art.arcane.adapt.api.world.BuildBatches.start(api().place(block(3), FakeBlockState.of("stone")).free().build());
      platform.scheduler().advance(2);
      art.arcane.adapt.api.world.BuildBatches.start(api().place(block(3), FakeBlockState.of("stone")).build());
      platform.scheduler().advance(2);
    } finally {
      subscription.cancel();
    }

    assertThat(paid).containsExactly(true, false);
    assertThat(blocks).containsExactly(block(2), block(3));
  }

  private art.arcane.adapt.api.world.BuildBatch.Builder api() {
    return art.arcane.adapt.api.world.BuildBatch.of(owner(), player);
  }

  private Adaptation<?> owner() {
    return adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(Id.parse(OWNER));
  }

  private BlockRef block(int x) {
    return platform.world().blockAt(new BlockPos(x, Y, 0));
  }
}
