package art.arcane.adapt.content.skill;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ItemTypeScanTest {
  private static final int SLOTS = 200_000;
  private static final int TYPES = 500;
  private static final int BUDGET = 2048;

  @Test
  void aHugeContainerIsReadWithinTheBudgetAndReportsEachTypeOnce() {
    FakeContainer container = new FakeContainer(SLOTS);
    List<FakeItem> kinds = new ArrayList<>(TYPES);
    for (int type = 0; type < TYPES; type++) {
      kinds.add(FakeItem.of("test_item_" + type));
    }
    for (int slot = 0; slot < SLOTS; slot += 2) {
      container.setItem(slot, kinds.get((slot / 7) % TYPES));
    }
    ItemTypeScan scan = new ItemTypeScan(container, 0);
    List<Id> reported = new ArrayList<>();
    ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    long slowestStepNanos = 0L;
    int steps = 0;

    while (!scan.done()) {
      long before = threads.getCurrentThreadCpuTime();
      int read = scan.advance(BUDGET, reported::add);
      slowestStepNanos = Math.max(slowestStepNanos, threads.getCurrentThreadCpuTime() - before);
      assertThat(read).isBetween(1, BUDGET);
      steps++;
    }

    Set<Id> distinct = new HashSet<>(reported);
    assertThat(reported).hasSize(TYPES);
    assertThat(distinct).hasSize(TYPES);
    assertThat(steps).isEqualTo((SLOTS + BUDGET - 1) / BUDGET);
    assertThat(scan.advance(BUDGET, reported::add)).isZero();
    assertThat(reported).hasSize(TYPES);
    assertThat(slowestStepNanos).isLessThan(20_000_000L);
  }

  @Test
  void aResumedScanStartsAtItsCursor() {
    FakeContainer container = new FakeContainer(4);
    container.setItem(0, FakeItem.of("stone"));
    container.setItem(3, FakeItem.of("dirt"));
    List<Id> reported = new ArrayList<>();

    new ItemTypeScan(container, 2).advance(BUDGET, reported::add);

    assertThat(reported).containsExactly(Id.minecraft("dirt"));
  }
}
