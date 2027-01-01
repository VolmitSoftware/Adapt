package art.arcane.adapt.engine.data;

import art.arcane.adapt.engine.data.unit.PlacementStamp;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import art.arcane.volmlib.util.mantle.runtime.TectonicPlate;
import art.arcane.volmlib.util.matter.Matter;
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
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Regions read ahead of their first use. Values sit on both sides of region borders; tasks wait until a test runs them. */
@Timeout(60)
class MantlePrefetchTest extends MatterWorldTestBase {
  private static final int HEIGHT = 384;
  private static final int[] BORDERS = {-513, -512, -1, 0, 512};
  private static final List<Long> SAVED = List.of(Mantle.key(-2, -2), Mantle.key(-1, -1), Mantle.key(0, 0), Mantle.key(1, 1));

  private final Deque<Runnable> tasks = new ArrayDeque<>();
  private AdaptMantle mantle;
  private MantleUpkeep upkeep;

  @BeforeEach
  void openSavedMantle() {
    AdaptMantle writer = open();
    for (int border : BORDERS) {
      writer.set(border, 70, border, stamp(border));
    }
    writer.close();
    mantle = open();
    upkeep = new MantleUpkeep(mantle, WORLD, tasks::add, System::currentTimeMillis);
  }

  @AfterEach
  void closeMantle() {
    mantle.close();
  }

  @Test
  void savedRegionsAreReadAheadWithTheirValues() {
    upkeep.requestLoads(SAVED);
    upkeep.requestLoads(SAVED);
    assertThat(tasks).hasSize(1);
    runAll();

    assertThat(mantle.getLoadedRegions().keySet()).containsExactlyInAnyOrderElementsOf(SAVED);
    for (int border : BORDERS) {
      assertThat(mantle.get(border, 70, border, PlacementStamp.class)).as("at %d", border).isEqualTo(stamp(border));
    }
  }

  @Test
  void aRegionWithoutDataIsNeitherLoadedNorCreated() {
    upkeep.requestLoads(List.of(Mantle.key(40, -40)));
    runAll();

    assertThat(mantle.getLoadedRegionCount()).isZero();
    mantle.close();
    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 40, -40)).doesNotExist();
  }

  @Test
  void aLateLoadKeepsWhatABlockEventReadAndWroteFirst() {
    upkeep.requestLoads(SAVED);
    for (int border : BORDERS) {
      assertThat(mantle.get(border, 70, border, PlacementStamp.class)).as("first lookup at %d", border).isEqualTo(stamp(border));
      mantle.set(border, 70, border, stamp(border + 1_000));
    }
    TectonicPlate<Matter> plate = mantle.getLoadedRegion(-1, -1);

    runAll();

    assertThat(mantle.getLoadedRegion(-1, -1)).isSameAs(plate);
    mantle.close();
    mantle = open();
    for (int border : BORDERS) {
      assertThat(mantle.get(border, 70, border, PlacementStamp.class)).as("at %d", border).isEqualTo(stamp(border + 1_000));
    }
  }

  @Test
  void aLoadLeftOverFromAnUnloadedWorldReachesNeitherMantle() {
    upkeep.requestLoads(SAVED);
    mantle.close();
    AdaptMantle reloaded = open();
    try {
      reloaded.set(0, 70, 0, stamp(7));

      runAll();

      assertThat(mantle.getLoadedRegionCount()).isZero();
      assertThat(reloaded.getLoadedRegions().keySet()).containsExactly(Mantle.key(0, 0));
      assertThat(reloaded.get(0, 70, 0, PlacementStamp.class)).isEqualTo(stamp(7));
    } finally {
      reloaded.close();
    }
    mantle = open();
    assertThat(mantle.get(0, 70, 0, PlacementStamp.class)).isEqualTo(stamp(7));
  }

  @Test
  void stoppedUpkeepDropsTheLoadsThatWait() {
    upkeep.requestLoads(SAVED);

    upkeep.stop();
    upkeep.requestLoads(List.of(Mantle.key(0, 0)));
    runAll();

    assertThat(mantle.getLoadedRegionCount()).isZero();
  }

  @Test
  void askingForALoadedRegionStartsNoWorkAndLeavesItsIdleTimeAlone() throws InterruptedException {
    Long region = Mantle.key(0, 0);
    upkeep.requestLoads(List.of(region));
    runAll();
    long used = mantle.lastUsed(region);
    // Longer than the interval in which the mantle keeps an earlier use stamp.
    Thread.sleep(300L);

    upkeep.requestLoads(List.of(region));
    mantle.load(region);

    assertThat(tasks).isEmpty();
    assertThat(mantle.lastUsed(region)).isEqualTo(used);
  }

  @Test
  void onlyABoundedNumberOfLoadsWaits() {
    List<Long> regions = new ArrayList<>();
    for (int region = 0; region < MantleUpkeep.MAX_WAITING_LOADS * 2; region++) {
      regions.add(Mantle.key(100 + region, 100));
    }

    upkeep.requestLoads(regions);

    int ran = 0;
    while (!tasks.isEmpty()) {
      assertThat(tasks).hasSize(1);
      tasks.remove().run();
      ran++;
    }
    assertThat(ran).isEqualTo(MantleUpkeep.MAX_WAITING_LOADS / MantleUpkeep.REGIONS_PER_TASK);
  }

  @Test
  void waitingLoadsNeverHoldUpSavesOrEvictions() {
    AtomicLong ahead = new AtomicLong();
    upkeep = new MantleUpkeep(mantle, WORLD, tasks::add, () -> System.currentTimeMillis() + ahead.get());
    int turns = 2;
    int plates = MantleUpkeep.REGIONS_PER_TASK / 2 * turns;
    for (int plate = 0; plate < plates; plate++) {
      mantle.set((plate + 10) << 9, 70, 3, stamp(plate));
    }

    upkeep.requestSave();
    runWithLoadsArriving(turns, 1_000);

    for (int plate = 0; plate < plates; plate++) {
      assertThat(Mantle.fileForRegion(mantleFolder(WORLD), plate + 10, 0)).as("plate %d", plate).exists();
    }
    ahead.set(MantleUpkeep.IDLE_MILLIS + 1_000L);
    upkeep.requestEviction(Set.of());
    runWithLoadsArriving(turns, 2_000);
    assertThat(mantle.getLoadedRegionCount()).isZero();
  }

  @Test
  void aRegionThatCouldNotBeCheckedIsNotTakenForEmpty() {
    File folder = mantleFolder(WORLD);
    File file = Mantle.fileForRegion(folder, 0, 0);
    assumeTrue(folder.setExecutable(false));
    try {
      assumeFalse(file.exists(), "the folder stays readable for this user");

      upkeep.requestLoads(SAVED);
      runAll();

      assertThat(mantle.getLoadedRegionCount()).isZero();
      assertThat(mantle.hasTectonicPlate(0, 0)).isTrue();
    } finally {
      assertThat(folder.setExecutable(true)).isTrue();
    }
    assertThat(mantle.get(0, 70, 0, PlacementStamp.class)).isEqualTo(stamp(0));
    upkeep.requestLoads(SAVED);
    runAll();
    assertThat(mantle.getLoadedRegions().keySet()).containsExactlyInAnyOrderElementsOf(SAVED);
  }

  @Test
  void aDamagedRegionIsTriedAheadOnceAndStaysAsItIs() throws IOException {
    File file = Mantle.fileForRegion(mantleFolder(WORLD), 0, 0);
    byte[] healthy = Files.readAllBytes(file.toPath());
    byte[] damaged = {1, 2, 3};
    Files.write(file.toPath(), damaged);

    upkeep.requestLoads(SAVED);
    runAll();

    assertThat(mantle.getLoadedRegions().keySet())
        .containsExactlyInAnyOrder(Mantle.key(-2, -2), Mantle.key(-1, -1), Mantle.key(1, 1));
    assertThat(file).hasBinaryContent(damaged);
    assertThatThrownBy(() -> mantle.get(0, 70, 0, PlacementStamp.class)).isInstanceOf(RuntimeException.class);
    Files.write(file.toPath(), healthy);
    upkeep.requestLoads(List.of(Mantle.key(0, 0)));
    runAll();
    assertThat(mantle.getLoadedRegions()).doesNotContainKey(Mantle.key(0, 0));
  }

  @Test
  void readingAheadEndsAfterTooManyDamagedRegions() throws IOException {
    List<Long> damaged = new ArrayList<>();
    for (int region = 0; region < MantleUpkeep.MAX_UNREADABLE; region++) {
      damaged.add(Mantle.key(50 + region, 0));
      Files.write(Mantle.fileForRegion(mantleFolder(WORLD), 50 + region, 0).toPath(), new byte[] {1, 2, 3});
    }
    upkeep.requestLoads(damaged);
    runAll();

    upkeep.requestLoads(SAVED);
    runAll();

    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertThat(mantle.get(0, 70, 0, PlacementStamp.class)).isEqualTo(stamp(0));
  }

  private AdaptMantle open() {
    return WorldData.openMantle(WORLD, mantleFolder(WORLD), HEIGHT);
  }

  // Every turn starts with a full task's worth of loads that were not asked for before.
  private void runWithLoadsArriving(int turns, int firstRegion) {
    for (int turn = 0; turn < turns; turn++) {
      List<Long> arriving = new ArrayList<>();
      for (int load = 0; load < MantleUpkeep.REGIONS_PER_TASK; load++) {
        arriving.add(Mantle.key(firstRegion + turn * MantleUpkeep.REGIONS_PER_TASK + load, 500));
      }
      upkeep.requestLoads(arriving);
      tasks.remove().run();
    }
  }

  private void runAll() {
    while (!tasks.isEmpty()) {
      tasks.remove().run();
    }
  }

  private static PlacementStamp stamp(int value) {
    return new PlacementStamp(value, value + 1, value + 2);
  }
}
