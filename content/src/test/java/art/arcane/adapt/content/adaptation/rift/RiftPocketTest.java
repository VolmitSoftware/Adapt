package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pulling from the ender chest never merges stacks that differ beyond their item id. */
class RiftPocketTest {
  private static final Id STONE = Id.minecraft("stone");

  @Test
  void pullIntoAnEmptyHandKeepsDifferentVariantsApart() {
    FakePlayer player = player();
    FakeItem named = new FakeItem(STONE, 1);
    named.setDisplayName("A");
    player.enderChest().setItem(0, named);
    player.enderChest().setItem(1, new FakeItem(STONE, 63));

    pocket().pull(player, STONE, 64, true);

    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(stoneCount(player, false)).isEqualTo(63);
    assertThat(stoneCount(player, true)).isEqualTo(1);
  }

  @Test
  void refillNeverMergesAnotherVariantIntoTheHand() {
    FakePlayer player = player();
    FakeItem named = new FakeItem(STONE, 1);
    named.setDisplayName("A");
    player.inventory().setMainHand(named);
    player.enderChest().setItem(0, new FakeItem(STONE, 63));

    pocket().pull(player, STONE, 63, true);

    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(stoneCount(player, false)).isEqualTo(63);
  }

  private static RiftPocket pocket() {
    Adaptation<?> owner = mock(Adaptation.class);
    when(owner.hasActiveAdaptation(any(PlayerRef.class))).thenReturn(true);
    return new RiftPocket(owner, (PlayerRef p, Id type) -> true);
  }

  private static FakePlayer player() {
    return new FakePlayer("Pocket", new Loc(new FakeWorld("world"), 0, 64, 0));
  }

  /** Counts stone in the player's inventory and ender chest, either the named variant or the plain one. */
  private static int stoneCount(FakePlayer player, boolean namedVariant) {
    int total = 0;
    for (ItemRef stack : player.inventory().contents()) {
      total += count(stack, namedVariant);
    }
    for (int slot = 0; slot < player.enderChest().size(); slot++) {
      total += count(player.enderChest().item(slot), namedVariant);
    }
    return total;
  }

  private static int count(ItemRef stack, boolean namedVariant) {
    if (stack == null || !stack.type().equals(STONE) || stack.hasDisplayName() != namedVariant) {
      return 0;
    }
    return stack.amount();
  }
}
