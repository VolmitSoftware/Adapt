package art.arcane.adapt.engine.data;

import art.arcane.adapt.engine.data.unit.PlacementStamp;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Tasks queue here until a test runs them, and the clock is ahead of the mantle's by {@link #ahead}. */
@Timeout(60)
class MantleUpkeepTest extends MatterWorldTestBase {
  private static final int HEIGHT = 384;
  private static final int REGIONS = MantleUpkeep.REGIONS_PER_TASK * 2 + 3;

  private final Deque<Runnable> tasks = new ArrayDeque<>();
  private final AtomicLong ahead = new AtomicLong(MantleUpkeep.IDLE_MILLIS + 1_000L);
  private AdaptMantle mantle;
  private MantleUpkeep upkeep;

  @BeforeEach
  void openMantle() {
    mantle = WorldData.openMantle(WORLD, mantleFolder(WORLD), HEIGHT);
    upkeep = new MantleUpkeep(mantle, WORLD, tasks::add, () -> System.currentTimeMillis() + ahead.get());
  }

  @AfterEach
  void closeMantle() {
    mantle.close();
  }

  @Test
  void idleRegionsLeaveMemoryAFewPerTaskAndKeepTheirValues() {
    fill();

    upkeep.requestEviction(Set.of());
    runOne();

    assertThat(mantle.getLoadedRegionCount()).isEqualTo(REGIONS - MantleUpkeep.REGIONS_PER_TASK);
    assertThat(tasks).hasSize(1);
    runAll();
    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertFilled(mantle);
  }

  @Test
  void usedAndKeptRegionsStayLoaded() {
    fill();
    ahead.set(0L);
    upkeep.requestEviction(Set.of());
    runAll();
    assertThat(mantle.getLoadedRegionCount()).isEqualTo(REGIONS);

    ahead.set(MantleUpkeep.IDLE_MILLIS + 1_000L);
    upkeep.requestEviction(Set.of(Mantle.key(0, 0), Mantle.key(4, 0)));
    runAll();

    assertThat(mantle.getLoadedRegions().keySet()).containsExactlyInAnyOrder(Mantle.key(0, 0), Mantle.key(4, 0));
  }

  @Test
  void aRegionUsedWhileItWaitsForItsEvictionStaysLoaded() {
    fill();
    upkeep.requestEviction(Set.of());
    runOne();
    ahead.set(0L);

    runAll();

    assertThat(mantle.getLoadedRegionCount()).isEqualTo(REGIONS - MantleUpkeep.REGIONS_PER_TASK);
  }

  @Test
  void aSaveWritesEveryRegionAndUnloadsNone() {
    fill();

    upkeep.requestSave();
    runAll();

    assertThat(mantle.getLoadedRegionCount()).isEqualTo(REGIONS);
    AdaptMantle fresh = WorldData.openMantle(WORLD, mantleFolder(WORLD), HEIGHT);
    try {
      assertFilled(fresh);
    } finally {
      fresh.close();
    }
  }

  @Test
  void requestsShareOneQueuedTask() {
    fill();

    upkeep.requestSave();
    upkeep.requestSave();
    upkeep.requestEviction(Set.of());

    assertThat(tasks).hasSize(1);
    runAll();
    assertThat(mantle.getLoadedRegionCount()).isZero();
  }

  @Test
  void aRegionThatCannotBeWrittenStaysLoadedUntilItCan() throws IOException {
    fill();
    File blocker = blockWrites(WORLD);
    upkeep.requestSave();
    upkeep.requestEviction(Set.of());
    runAll();
    assertThat(mantle.getLoadedRegionCount()).isEqualTo(REGIONS);
    assertFilled(mantle);

    Files.delete(blocker.toPath());
    upkeep.requestEviction(Set.of());
    runAll();

    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertFilled(mantle);
  }

  @Test
  void aRegionInUseIsLeftAloneAndStaysUsable() {
    mantle.set(1, 1, 1, stamp(1));
    long region = Mantle.key(0, 0);
    assertThat(mantle.getLoadedRegion(0, 0).pin()).isTrue();
    try {
      assertThat(mantle.save(region)).isFalse();
      assertThat(mantle.evict(region)).isFalse();
      assertThat(mantle.get(1, 1, 1, PlacementStamp.class)).isEqualTo(stamp(1));
    } finally {
      mantle.getLoadedRegion(0, 0).unpin();
    }
    assertThat(mantle.save(region)).isTrue();
    assertThat(mantle.getLoadedRegionCount()).isEqualTo(1);
  }

  @Test
  void aClosedMantleEndsTheWork() {
    fill();
    upkeep.requestSave();
    runOne();
    assertThat(tasks).hasSize(1);
    mantle.close();

    runAll();

    assertThat(tasks).isEmpty();
  }

  @Test
  void savesEvictionsAndLoadsRacingWritersLoseNoValue() throws Exception {
    int writers = 4;
    ExecutorService pool = Executors.newFixedThreadPool(writers);
    try {
      List<Future<?>> writing = new ArrayList<>();
      for (int writer = 0; writer < writers; writer++) {
        int owner = writer;
        writing.add(pool.submit(() -> {
          for (int position = 0; position < 4_096; position++) {
            int x = (position & 15) + owner * 512;
            mantle.set(x, position >> 8, (position >> 4) & 15, stamp(position));
            assertThat(mantle.get(x, position >> 8, (position >> 4) & 15, PlacementStamp.class)).isEqualTo(stamp(position));
          }
        }));
      }
      while (writing.stream().anyMatch(result -> !result.isDone())) {
        for (int region = 0; region < writers; region++) {
          mantle.save(Mantle.key(region, 0));
          mantle.evict(Mantle.key(region, 0));
          mantle.load(Mantle.key(region, 0));
        }
      }
      for (Future<?> result : writing) {
        result.get(30, TimeUnit.SECONDS);
      }
    } finally {
      pool.shutdownNow();
    }

    for (int writer = 0; writer < writers; writer++) {
      for (int position = 0; position < 4_096; position++) {
        assertThat(mantle.get((position & 15) + writer * 512, position >> 8, (position >> 4) & 15, PlacementStamp.class))
            .as("writer %d position %d", writer, position).isEqualTo(stamp(position));
      }
    }
  }

  private void fill() {
    for (int region = 0; region < REGIONS; region++) {
      mantle.set(region << 9, 10, 3, stamp(region));
    }
  }

  private static void assertFilled(AdaptMantle read) {
    for (int region = 0; region < REGIONS; region++) {
      assertThat(read.get(region << 9, 10, 3, PlacementStamp.class)).as("region %d", region).isEqualTo(stamp(region));
    }
  }

  private void runOne() {
    tasks.remove().run();
  }

  private void runAll() {
    while (!tasks.isEmpty()) {
      runOne();
    }
  }

  private static PlacementStamp stamp(int value) {
    return new PlacementStamp(value, value + 1, value + 2);
  }
}
