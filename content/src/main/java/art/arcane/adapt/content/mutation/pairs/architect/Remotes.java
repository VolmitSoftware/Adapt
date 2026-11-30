package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The Redstone Remotes a player carries, and pulsing one as if they had used it. */
final class Remotes {
  private Remotes() {
  }

  /** The bound remotes in the player's hands and inventory, main hand first, whose target is within {@code reach}. */
  static List<ItemRef> bound(PlayerRef player, double reach) {
    List<ItemRef> found = new ArrayList<>();
    List<ItemRef> carried = new ArrayList<>();
    carried.add(player.inventory().mainHand());
    carried.add(player.inventory().offHand());
    carried.addAll(player.inventory().contents());
    for (ItemRef item : carried) {
      Loc target = target(item);
      if (target != null && target.world() != null && target.world().equals(player.world())
          && target.distanceSquared(player.location()) <= reach * reach && !holds(found, item)) {
        found.add(item);
      }
    }
    return found;
  }

  /** Sends {@code remote}'s pulse for {@code player}; false when Redstone Remote is not registered. */
  static boolean pulse(PlayerRef player, ItemRef remote) {
    ArchitectWirelessRedstone wireless = ArchitectBuilds.find(ArchitectWirelessRedstone.ID, ArchitectWirelessRedstone.class);
    if (wireless == null || Parents.level(wireless, player) <= 0) {
      return false;
    }
    wireless.triggerPulse(player, remote);
    return true;
  }

  static @Nullable Loc target(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !BoundRedstoneTorch.hasItemData(item)) {
      return null;
    }
    BoundRedstoneTorch.Data data = BoundRedstoneTorch.getBinding(item);
    return data == null ? null : data.getLocation();
  }

  private static boolean holds(List<ItemRef> found, ItemRef item) {
    for (ItemRef existing : found) {
      if (existing == item) {
        return true;
      }
    }
    return false;
  }
}
