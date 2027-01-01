package art.arcane.adapt.engine.data;

import art.arcane.adapt.engine.data.unit.PlacementStamp;
import art.arcane.volmlib.util.mantle.io.IOWorkerSupport;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Only a region whose stored values changed is written, and a change is never taken for written before it is. */
@Timeout(60)
class MantleChangesTest extends MatterWorldTestBase {
  private static final int HEIGHT = 384;
  private static final long REGION = Mantle.key(0, 0);
  private static final long OLD = 1_000_000L;
  private static final PlacementStamp FIRST = new PlacementStamp(1, 2, 3);
  private static final PlacementStamp SECOND = new PlacementStamp(4, 5, 6);
  private static final PlacementStamp THIRD = new PlacementStamp(7, 8, 9);

  private AdaptMantle mantle;

  @BeforeEach
  void openMantle() {
    mantle = WorldData.openMantle(WORLD, mantleFolder(WORLD), HEIGHT);
  }

  @AfterEach
  void closeMantle() {
    mantle.close();
  }

  @Test
  void anUnchangedRegionIsNotWrittenAgain() {
    mantle.set(3, 70, 3, FIRST);
    assertThat(mantle.save(REGION)).isTrue();
    File file = agedFile();

    assertThat(mantle.save(REGION)).isTrue();
    assertThat(mantle.evict(REGION)).isTrue();
    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isEqualTo(FIRST);
    mantle.saveAll();

    assertThat(file.lastModified()).isEqualTo(OLD);
  }

  @Test
  void everyChangeAfterASaveReachesTheFile() {
    mantle.set(3, 70, 3, FIRST);
    mantle.set(300, 70, 300, FIRST);
    mantle.save(REGION);

    mantle.set(3, 70, 3, SECOND);
    mantle.save(REGION);
    assertThat(stored(3)).isEqualTo(SECOND);

    mantle.remove(3, 70, 3, PlacementStamp.class);
    mantle.save(REGION);
    assertThat(stored(3)).isNull();
    assertThat(stored(300)).isEqualTo(FIRST);

    mantle.set(3, 70, 3, FIRST);
    mantle.evict(REGION);
    assertThat(stored(3)).isEqualTo(FIRST);
  }

  @Test
  void removingAValueThatIsNotStoredIsNoChange() {
    mantle.set(3, 70, 3, FIRST);
    mantle.save(REGION);
    File file = agedFile();

    mantle.remove(4, 70, 3, PlacementStamp.class);
    mantle.remove(200, 10, 200, PlacementStamp.class);
    mantle.evict(REGION);

    assertThat(file.lastModified()).isEqualTo(OLD);
  }

  @Test
  void lookupsAndRemovalsInLandWithoutDataLoadAndCreateNothing() {
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isNull();
    mantle.remove(3, 70, 3, PlacementStamp.class);
    mantle.iterateExisting(0, 0, PlacementStamp.class, (x, y, z, value) -> {
      throw new AssertionError("nothing is stored");
    });

    assertThat(mantle.getLoadedRegionCount()).isZero();
    mantle.close();
    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 0, 0)).doesNotExist();
  }

  @Test
  void aRegionWrittenAfterALookupFoundNothingIsFoundAgain() {
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isNull();
    mantle.set(3, 70, 3, FIRST);

    assertThat(mantle.evict(REGION)).isTrue();

    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isEqualTo(FIRST);
  }

  @Test
  void aFailedWriteLeavesTheChangeForTheNextOne() throws IOException {
    mantle.set(3, 70, 3, FIRST);
    File blocker = blockWrites(WORLD);
    assertThatThrownBy(() -> mantle.save(REGION)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> mantle.evict(REGION)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> mantle.saveAll()).isInstanceOf(IllegalStateException.class);
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isEqualTo(FIRST);

    Files.delete(blocker.toPath());

    assertThat(mantle.save(REGION)).isTrue();
    assertThat(stored(3)).isEqualTo(FIRST);
  }

  @Test
  void aChangeMadeWhileTheLastSaveStillWritesReachesTheNextOne() throws Exception {
    mantle.set(3, 70, 3, FIRST);
    mantle.save(REGION);
    mantle.set(3, 70, 3, SECOND);
    String name = Mantle.fileForRegion(mantleFolder(WORLD), 0, 0).getName();
    ExecutorService saver = Executors.newSingleThreadExecutor();
    try (IOWorkerSupport holder = new IOWorkerSupport(mantleFolder(WORLD))) {
      // The save cannot replace the file while its channel is held here, after it has encoded and reopened the region.
      Future<Boolean> saved = holder.withChannel(name, channel -> {
        Future<Boolean> saving = saver.submit(() -> mantle.save(REGION));
        awaitStagedFile();
        mantle.set(3, 70, 3, THIRD);
        return saving;
      });
      assertThat(saved.get(30, TimeUnit.SECONDS)).isTrue();
    } finally {
      saver.shutdownNow();
    }
    assertThat(stored(3)).isEqualTo(SECOND);

    assertThat(mantle.evict(REGION)).isTrue();

    assertThat(mantle.getLoadedRegionCount()).isZero();
    assertThat(stored(3)).isEqualTo(THIRD);
  }

  @Test
  void anUnchangedRegionUnderTheOlderFileNameKeepsItsData() throws IOException {
    mantle.set(3, 70, 3, FIRST);
    mantle.close();
    File current = Mantle.fileForRegion(mantleFolder(WORLD), 0, 0);
    File older = Mantle.oldFileForRegion(mantleFolder(WORLD), REGION);
    Files.move(current.toPath(), older.toPath());
    openMantle();
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isEqualTo(FIRST);

    assertThat(mantle.evict(REGION)).isTrue();

    assertThat(current).exists();
    assertThat(older).doesNotExist();
    assertThat(mantle.get(3, 70, 3, PlacementStamp.class)).isEqualTo(FIRST);
  }

  private void awaitStagedFile() {
    File staging = new File(mantleFolder(WORLD), ".tmp");
    String[] staged = staging.list();
    for (int wait = 0; wait < 1_000 && (staged == null || staged.length == 0); wait++) {
      LockSupport.parkNanos(10_000_000L);
      staged = staging.list();
    }
    assertThat(staged).isNotEmpty();
  }

  private File agedFile() {
    File file = Mantle.fileForRegion(mantleFolder(WORLD), 0, 0);
    assertThat(file.setLastModified(OLD)).isTrue();
    return file;
  }

  // What a mantle that starts from the files reads at x, 70, x.
  private PlacementStamp stored(int x) {
    AdaptMantle fresh = WorldData.openMantle(WORLD, mantleFolder(WORLD), HEIGHT);
    try {
      return fresh.get(x, 70, x, PlacementStamp.class);
    } finally {
      fresh.close();
    }
  }
}
