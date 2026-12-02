package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The Redstone Remotes a player carries, and pulsing one as if they had used it. */
final class Remotes {
  private static final int OFF_HAND_SLOT = 40;

  private Remotes() {
  }

  /** The bound remotes in the player's hands and inventory, main hand first, whose target is within {@code reach}. */
  static List<ItemRef> bound(PlayerRef player, double reach) {
    PlayerInventoryRef inventory = player.inventory();
    List<ItemRef> carried = new ArrayList<>();
    carried.add(inventory.mainHand());
    carried.add(inventory.offHand());
    int held = inventory.heldSlot();
    List<ItemRef> contents = inventory.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      if (slot != held && slot != OFF_HAND_SLOT) {
        carried.add(contents.get(slot));
      }
    }
    List<ItemRef> found = new ArrayList<>();
    for (ItemRef item : carried) {
      Loc target = target(item);
      if (target != null && target.world() != null && target.world().equals(player.world())
          && target.distanceSquared(player.location()) <= reach * reach) {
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

  /** Sends {@code remote}'s pulse with its signal arc leaving {@code from}. */
  static boolean pulse(PlayerRef player, ItemRef remote, Vec3 from) {
    ArchitectWirelessRedstone wireless = ArchitectBuilds.find(ArchitectWirelessRedstone.ID, ArchitectWirelessRedstone.class);
    if (wireless == null || Parents.level(wireless, player) <= 0) {
      return false;
    }
    wireless.triggerPulse(player, remote, from);
    return true;
  }

  static @Nullable Loc target(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !BoundRedstoneTorch.hasItemData(item)) {
      return null;
    }
    BoundRedstoneTorch.Data data = BoundRedstoneTorch.getBinding(item);
    return data == null ? null : data.getLocation();
  }
}
