package art.arcane.adapt.platform.entity;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryRoomTest {
  private static final int HUGE = 200_000;

  @Test
  void countsFreeSlotsAndPartialStacks() {
    FakeInventory inventory = filled(new FakeInventory(), "stone");
    inventory.setItem(4, FakeItem.of("raw_iron").copyWithAmount(60));

    assertThat(inventory.remainingAfterAdd(FakeItem.of("raw_iron").copyWithAmount(10))).isEqualTo(6);
    assertThat(inventory.remainingAfterAdd(FakeItem.of("raw_iron").copyWithAmount(4))).isZero();

    inventory.clear(7);
    assertThat(inventory.remainingAfterAdd(FakeItem.of("raw_iron").copyWithAmount(10))).isZero();
  }

  @Test
  void armourAndOffHandSlotsNeverTakeItems() {
    FakeInventory inventory = filled(new FakeInventory(), "stone");

    assertThat(inventory.remainingAfterAdd(FakeItem.of("coal").copyWithAmount(3))).isEqualTo(3);
  }

  @Test
  void moddedStoragePastTheVanillaSlotsHasRoom() {
    FakeInventory inventory = new FakeInventory(64);
    for (int index = 0; index < 36; index++) {
      inventory.setItem(inventory.storageSlot(index), FakeItem.of("stone").copyWithAmount(64));
    }

    assertThat(inventory.remainingAfterAdd(FakeItem.of("coal").copyWithAmount(3))).isZero();
    assertThat(inventory.addItem(FakeItem.of("coal").copyWithAmount(3))).isEmpty();
    assertThat(inventory.item(inventory.storageSlot(36)).type()).isEqualTo(FakeItem.of("coal").type());
  }

  @Test
  void hugeInventoryFindsTheLastFreeSlotAndRepeatsCheaply() {
    FakeInventory inventory = filled(new FakeInventory(HUGE), "stone");
    int last = inventory.storageSlots() - 1;
    inventory.clear(inventory.storageSlot(last));
    ItemRef coal = FakeItem.of("coal").copyWithAmount(16);

    assertThat(inventory.remainingAfterAdd(coal)).isZero();

    long cpu = cpuNanos(() -> {
      for (int check = 0; check < 10_000; check++) {
        assertThat(inventory.remainingAfterAdd(coal)).isZero();
      }
    });
    assertThat(cpu / 10_000L).isLessThan(20_000L);
  }

  @Test
  void fullHugeInventoryIsScannedOncePerStamp() {
    AtomicInteger visits = new AtomicInteger();
    InventoryRoom room = new InventoryRoom();
    InventoryRoom.Slots full = (int slot, int amount) -> {
      visits.incrementAndGet();
      return 0;
    };

    assertThat(room.remaining(HUGE, 5, full, "coal", 1L)).isEqualTo(5);
    assertThat(visits).hasValue(HUGE);

    long cpu = cpuNanos(() -> {
      for (int check = 0; check < 10_000; check++) {
        assertThat(room.remaining(HUGE, 5, full, "coal", 1L)).isEqualTo(5);
      }
    });
    assertThat(visits).hasValue(HUGE);
    assertThat(cpu / 10_000L).isLessThan(20_000L);

    assertThat(room.remaining(HUGE, 5, full, "coal", 2L)).isEqualTo(5);
    assertThat(visits).hasValue(HUGE * 2);
    assertThat(room.remaining(HUGE, 5, (int slot, int amount) -> slot == 7 ? amount : 0, "coal", 2L)).isEqualTo(5);
    assertThat(room.remaining(HUGE, 5, (int slot, int amount) -> slot == 7 ? amount : 0, "iron", 2L)).isZero();
  }

  private static FakeInventory filled(FakeInventory inventory, String type) {
    for (int index = 0; index < inventory.storageSlots(); index++) {
      inventory.setItem(inventory.storageSlot(index), FakeItem.of(type).copyWithAmount(64));
    }
    return inventory;
  }

  private static long cpuNanos(Runnable work) {
    ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    long start = threads.getCurrentThreadCpuTime();
    work.run();
    return threads.getCurrentThreadCpuTime() - start;
  }
}
