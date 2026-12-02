package art.arcane.adapt.content.item;

import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StoredItemTest {
  private static final DataKey<ChronoTimeBottle.Data> BOTTLE_DATA =
      DataKey.of(ChronoTimeBottle.ITEM.dataKey(), ChronoTimeBottle.ITEM.codec());

  @Test
  void registeredStackWithoutDataIsAnEmptyBottle() {
    FakeItem bottle = new FakeItem(ChronoTimeBottle.ITEM.id(), 1);

    assertThat(ChronoTimeBottle.isBindableItem(bottle)).isTrue();
    assertThat(ChronoTimeBottle.getStoredSeconds(bottle)).isZero();
  }

  @Test
  void registeredStackReadsItsStoredTime() {
    FakeItem bottle = new FakeItem(ChronoTimeBottle.ITEM.id(), 1);
    bottle.data().set(BOTTLE_DATA, new ChronoTimeBottle.Data(12D));

    assertThat(ChronoTimeBottle.getStoredSeconds(bottle)).isEqualTo(12D);
  }

  @Test
  void plainPotionIsNoBottle() {
    assertThat(ChronoTimeBottle.isBindableItem(new FakeItem(Id.minecraft("potion"), 1))).isFalse();
  }

  @Test
  void potionCarryingBottleDataIsABottle() {
    FakeItem bottle = new FakeItem(Id.minecraft("potion"), 1);
    bottle.data().set(BOTTLE_DATA, new ChronoTimeBottle.Data(3D));

    assertThat(ChronoTimeBottle.getStoredSeconds(bottle)).isEqualTo(3D);
  }
}
