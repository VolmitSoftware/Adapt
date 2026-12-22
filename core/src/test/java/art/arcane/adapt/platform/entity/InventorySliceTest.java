package art.arcane.adapt.platform.entity;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InventorySliceTest {
  private static final Id SADDLE = Id.minecraft("saddle");
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id DIRT = Id.minecraft("dirt");

  @Test
  void slotsAreCountedFromTheStartOfTheSlice() {
    FakeContainer base = horse();
    base.setItem(2, new FakeItem(COBBLE, 5));
    InventorySlice pack = new InventorySlice(base, 2, 3);

    assertThat(pack.size()).isEqualTo(3);
    assertThat(pack.item(0).type()).isEqualTo(COBBLE);
    pack.setItem(2, new FakeItem(DIRT, 1));
    assertThat(base.item(4).type()).isEqualTo(DIRT);
    pack.clear(0);
    assertThat(base.item(2).isEmpty()).isTrue();
  }

  @Test
  void removingAndCountingNeverReachTheSlotsBeforeTheSlice() {
    FakeContainer base = horse();
    base.setItem(0, new FakeItem(COBBLE, 64));
    base.setItem(3, new FakeItem(COBBLE, 10));
    InventorySlice pack = new InventorySlice(base, 2, 3);

    assertThat(pack.contains(COBBLE, 10)).isTrue();
    assertThat(pack.contains(COBBLE, 11)).isFalse();
    assertThat(pack.first(COBBLE)).isEqualTo(1);
    assertThat(pack.removeItem(COBBLE, 30)).isEqualTo(10);
    assertThat(base.item(0).amount()).isEqualTo(64);
    assertThat(base.item(3).isEmpty()).isTrue();
  }

  @Test
  void similarRemovalStopsAtTheAmountAsked() {
    FakeContainer base = horse();
    base.setItem(2, new FakeItem(COBBLE, 20));
    base.setItem(4, new FakeItem(COBBLE, 20));
    InventorySlice pack = new InventorySlice(base, 2, 3);
    ItemRef template = new FakeItem(COBBLE, 1);

    assertThat(pack.containsAtLeast(template, 40)).isTrue();
    assertThat(pack.removeSimilar(template, 25)).isEqualTo(25);
    assertThat(pack.contents()).extracting(ItemRef::amount).containsExactly(0, 0, 15);
  }

  @Test
  void addingFillsMatchingStacksThenEmptySlotsAndReturnsWhatDidNotFit() {
    FakeContainer base = horse();
    base.setItem(0, new FakeItem(SADDLE, 1));
    base.setItem(3, new FakeItem(COBBLE, 60));
    base.setItem(2, new FakeItem(DIRT, 64));
    InventorySlice pack = new InventorySlice(base, 2, 3);

    List<ItemRef> left = pack.addItem(new FakeItem(COBBLE, 74));

    assertThat(base.item(3).amount()).isEqualTo(64);
    assertThat(base.item(4).amount()).isEqualTo(64);
    assertThat(left).extracting(ItemRef::amount).containsExactly(6);
    assertThat(base.item(0).type()).isEqualTo(SADDLE);
    assertThat(base.item(1).isEmpty()).isTrue();
  }

  private static FakeContainer horse() {
    return new FakeContainer(5);
  }
}
