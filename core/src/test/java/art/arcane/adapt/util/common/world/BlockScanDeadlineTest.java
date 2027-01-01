package art.arcane.adapt.util.common.world;

import art.arcane.adapt.engine.tick.TickPressure;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** Scans have 100 ticks to finish, and slow ticks must not take reads they may need later. */
class BlockScanDeadlineTest {
  private final ArrayDeque<Runnable> ticks = new ArrayDeque<>();
  private final List<RegionTask> regionTasks = new ArrayList<>();
  private final List<BlockScanScheduler.ScanResult> completed = new ArrayList<>();
  private MockedStatic<Tasks> tasks;
  private WorldRef world;
  private int regionDelay;
  private int tick;
  private int reads;

  @BeforeEach
  void start() {
    world = mock(WorldRef.class, withSettings().stubOnly());
    BlockRef stone = mock(BlockRef.class, withSettings().stubOnly());
    when(stone.type()).thenReturn(Id.minecraft("stone"));
    when(world.minHeight()).thenReturn(-64);
    when(world.maxHeight()).thenReturn(320);
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
    when(world.blockAt(anyInt(), anyInt(), anyInt())).thenReturn(stone);
    tasks = mockStatic(Tasks.class);
    tasks.when(() -> Tasks.s(any(Runnable.class), eq(1))).thenAnswer(call -> {
      ticks.add(call.getArgument(0));
      return null;
    });
    tasks.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class))).thenAnswer(call -> {
      regionTasks.add(new RegionTask(tick + regionDelay, call.getArgument(1)));
      return true;
    });
  }

  @AfterEach
  void stop() {
    BlockScanScheduler.reset();
    TickPressure.reset();
    tasks.close();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aLateBurstThatNeedsEveryReadStillFinishes(boolean slowTicks) {
    unloaded();
    if (slowTicks) {
      overload();
    }
    submit(0L, 10, 4096);
    for (int i = 0; i < 10; i++) {
      runTick();
    }
    // These fill all 100 ticks of their own, so the first ten must already be done.
    submit(1L, 100, 4096);
    runUntilIdle();

    assertThat(completed).hasSize(110).noneMatch(BlockScanScheduler.ScanResult::budgetExpired);
  }

  @Test
  void scansThatCannotFinishEndAfterOneHundredTicks() {
    unloaded();
    submit(0L, 200, 4096);
    for (int i = 0; i < BlockScanScheduler.MAX_JOB_AGE_TICKS; i++) {
      runTick();
    }
    assertThat(completed).isEmpty();
    runUntilIdle();

    assertThat(completed).hasSize(200).allMatch(BlockScanScheduler.ScanResult::budgetExpired);
  }

  @Test
  void slowTicksSpendTheFullBudgetEvenlyAcrossACrowd() {
    overload();
    int[] perScan = new int[100];
    for (int i = 0; i < perScan.length; i++) {
      int scan = i;
      BlockScanScheduler.submit(this, new UUID(0L, i), builder(4096).matcher((Id ignored) -> {
        perScan[scan]++;
        return false;
      }).build());
    }
    for (int i = 0; i < 5; i++) {
      runTick();
    }

    int least = Arrays.stream(perScan).min().orElseThrow();
    int most = Arrays.stream(perScan).max().orElseThrow();
    assertThat(Arrays.stream(perScan).sum()).isEqualTo(5 * BlockScanScheduler.MAX_READS_PER_TICK);
    assertThat(least).isPositive();
    // 64 of the 100 scans run per tick, so none may be more than one turn ahead.
    assertThat(most - least).isLessThanOrEqualTo(BlockScanScheduler.MAX_READS_PER_TICK / BlockScanScheduler.MAX_JOBS_PER_TICK);
  }

  @Test
  void delayedRegionCallbacksFinishInTime() {
    regionized(3);
    submit(0L, 20, 2048);
    runUntilIdle();

    assertThat(completed).hasSize(20).noneMatch(BlockScanScheduler.ScanResult::budgetExpired);
  }

  @Test
  void onlyAScanWithUnreadSamplesReportsThatItsTimeRanOut() {
    regionized(BlockScanScheduler.MAX_JOB_AGE_TICKS + 5);
    BlockScanScheduler.submit(this, new UUID(0L, 1L), request(512));
    UUID partial = BlockScanScheduler.submit(this, new UUID(0L, 2L), request(4096));
    runUntilIdle();

    assertThat(completed).hasSize(2);
    for (BlockScanScheduler.ScanResult result : completed) {
      assertThat(result.budgetExpired()).isEqualTo(result.scanId().equals(partial));
    }
  }

  @Test
  void cancelledScansNeverCompleteAndFreeTheirReads() {
    submit(0L, 40, 4096);
    runTick();
    for (int i = 0; i < 39; i++) {
      BlockScanScheduler.cancel(this, new UUID(0L, i));
    }
    assertThat(runTick()).isEqualTo(BlockScanScheduler.MAX_READS_PER_JOB_TICK);
    runUntilIdle();

    assertThat(completed).hasSize(1).noneMatch(BlockScanScheduler.ScanResult::budgetExpired);
  }

  /** Samples in unloaded chunks spend the budget too, without hundreds of thousands of mock calls. */
  private void unloaded() {
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
  }

  private void overload() {
    for (int i = 0; i < 200; i++) {
      TickPressure.record(80D);
    }
  }

  private void regionized(int delay) {
    regionDelay = delay;
    tasks.when(Tasks::isFoliaThreading).thenReturn(true);
  }

  /** Each group needs its own number: a second scan for the same player replaces the first. */
  private void submit(long group, int scans, int samples) {
    for (int i = 0; i < scans; i++) {
      BlockScanScheduler.submit(this, new UUID(group, i), request(samples));
    }
  }

  private BlockScanScheduler.ScanRequest request(int samples) {
    return builder(samples).matcher((Id ignored) -> {
      reads++;
      return false;
    }).build();
  }

  private BlockScanScheduler.ScanRequest.Builder builder(int samples) {
    return BlockScanScheduler.ScanRequest.builder(new Loc(world, 0, 60, 0))
        .radius(12).denseRadius(12).maxSamples(samples).completion(completed::add);
  }

  /** Runs one server tick, due region callbacks first, and returns the blocks read. */
  private int runTick() {
    int before = reads;
    tick++;
    List<RegionTask> due = new ArrayList<>();
    for (Iterator<RegionTask> waiting = regionTasks.iterator(); waiting.hasNext(); ) {
      RegionTask task = waiting.next();
      if (task.due <= tick) {
        waiting.remove();
        due.add(task);
      }
    }
    for (RegionTask task : due) {
      task.run.run();
    }
    Runnable next = ticks.poll();
    if (next != null) {
      next.run();
    }
    return reads - before;
  }

  private void runUntilIdle() {
    int ran = 0;
    while (!ticks.isEmpty() || !regionTasks.isEmpty()) {
      runTick();
      assertThat(++ran).as("ticks until every scan ended").isLessThan(400);
    }
  }

  private record RegionTask(int due, Runnable run) {
  }
}
