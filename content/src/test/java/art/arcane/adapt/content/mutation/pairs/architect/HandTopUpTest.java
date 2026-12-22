package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Pulling a stack's like out of a store, as the wand and pack refills take it. */
class HandTopUpTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id DIRT = Id.minecraft("dirt");

  @Test
  void pullTakesUpToTheAskedCountAcrossSlots() {
    FakeInventory store = new FakeInventory();
    store.setItem(0, new FakeItem(COBBLE, 10));
    store.setItem(1, new FakeItem(DIRT, 64));
    store.setItem(2, new FakeItem(COBBLE, 20));

    int taken = HandTopUp.pull(store, new FakeItem(COBBLE, 1), 25);

    assertThat(taken).isEqualTo(25);
    assertThat(store.item(0) == null || store.item(0).isEmpty()).isTrue();
    assertThat(store.item(1).amount()).isEqualTo(64);
    assertThat(store.item(2).amount()).isEqualTo(5);
  }

  @Test
  void pullTakesOnlyWhatIsThere() {
    FakeInventory store = new FakeInventory();
    store.setItem(4, new FakeItem(COBBLE, 3));

    assertThat(HandTopUp.pull(store, new FakeItem(COBBLE, 1), 16)).isEqualTo(3);
    assertThat(HandTopUp.pull(store, new FakeItem(DIRT, 1), 16)).isZero();
  }

  @Test
  void storedSeesOnlyTheSameItem() {
    FakeInventory store = new FakeInventory();
    store.setItem(7, new FakeItem(COBBLE, 1));

    assertThat(HandTopUp.stored(store, new FakeItem(COBBLE, 1))).isTrue();
    assertThat(HandTopUp.stored(store, new FakeItem(DIRT, 1))).isFalse();
  }
}
