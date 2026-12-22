package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Which inventory changes restart the trajectory preview without a held-slot switch. */
class TrajectorySightSlotChangeTest {
  @Test
  void onlyTheSelectedSlotAndTheOffHandCount() {
    assertThat(RangedTrajectorySight.inHand(4, 4)).isTrue();
    assertThat(RangedTrajectorySight.inHand(40, 4)).isTrue();
    assertThat(RangedTrajectorySight.inHand(5, 4)).isFalse();
    assertThat(RangedTrajectorySight.inHand(20, 4)).isFalse();
  }

  @Test
  void aBowArrivingRestartsButWearOrALoadedCrossbowDoesNot() {
    assertThat(RangedTrajectorySight.sameType(FakeItem.empty(), FakeItem.tool("bow", 384))).isFalse();
    assertThat(RangedTrajectorySight.sameType(FakeItem.tool("bow", 384), FakeItem.empty())).isFalse();
    assertThat(RangedTrajectorySight.sameType(FakeItem.tool("bow", 384), FakeItem.tool("bow", 384))).isTrue();
    assertThat(RangedTrajectorySight.sameType(FakeItem.tool("crossbow", 465), FakeItem.tool("bow", 384))).isFalse();
    assertThat(RangedTrajectorySight.sameType(FakeItem.empty(), FakeItem.empty())).isTrue();
  }
}
