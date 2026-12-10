package art.arcane.adapt.engine.world;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mastery and capstone lookups read off the owner thread while the owner buys or refunds one must never latch a set
 * built from the map the write replaced.
 */
class PlayerDataMasteryCacheTest {
  private static final int ROUNDS = 20_000;
  private static final int OWNED = 64;

  @Test
  void aConcurrentMasteryReaderNeverLatchesAStaleSet() throws Exception {
    PlayerData data = new PlayerData();
    for (int i = 0; i < OWNED; i++) {
      data.addMastery(Id.of("test", "owned-" + i), 1);
    }
    Id bought = Id.of("test", "bought");
    Id other = Id.of("test", "owned-0");

    race(data::hasMastery, other, (boolean add) -> {
      if (add) {
        data.addMastery(bought, 5);
      } else {
        data.removeMastery(bought);
      }
    }, bought);
  }

  @Test
  void aConcurrentCapstoneReaderNeverLatchesAStaleSet() throws Exception {
    PlayerData data = new PlayerData();
    for (int i = 0; i < OWNED; i++) {
      data.addCapstone(Id.of("test", "owned-" + i), 1);
    }
    Id bought = Id.of("test", "bought");
    Id other = Id.of("test", "owned-0");

    race(data::hasCapstone, other, (boolean add) -> {
      if (add) {
        data.addCapstone(bought, 5);
      } else {
        data.removeCapstone(bought);
      }
    }, bought);
  }

  @Test
  void aConcurrentMasterworkReaderNeverLatchesAStaleSet() throws Exception {
    PlayerData data = new PlayerData();
    for (int i = 0; i < OWNED; i++) {
      data.addMasterwork(Id.of("test", "owned-" + i));
    }
    Id bought = Id.of("test", "bought");
    Id other = Id.of("test", "owned-0");

    race(data::isMasterworked, other, (boolean add) -> {
      if (add) {
        data.addMasterwork(bought);
      } else {
        data.removeMasterwork(bought);
      }
    }, bought);
  }

  private static void race(Predicate<Id> lookup, Id other, Toggle toggle, Id bought) throws Exception {
    AtomicBoolean running = new AtomicBoolean(true);
    AtomicLong reads = new AtomicLong();
    Thread reader = new Thread(() -> {
      while (running.get()) {
        lookup.test(other);
        reads.incrementAndGet();
      }
    }, "mastery-cache-reader");
    reader.setDaemon(true);
    reader.start();
    try {
      for (int round = 0; round < ROUNDS; round++) {
        boolean add = (round & 1) == 0;
        toggle.apply(!add);
        toggle.apply(add);
        long seen = reads.get();
        while (reads.get() < seen + 2L && reader.isAlive()) {
          Thread.onSpinWait();
        }
        assertThat(lookup.test(bought)).describedAs("round %d after %s", round, add ? "add" : "remove")
            .isEqualTo(add);
      }
    } finally {
      running.set(false);
      reader.join(5_000L);
    }
  }

  @FunctionalInterface
  private interface Toggle {
    void apply(boolean add);
  }
}
