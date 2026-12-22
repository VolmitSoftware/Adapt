package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/** Reading a Redstone Remote's bound block, and pulsing it as if the player had used it. */
final class Remotes {
  private Remotes() {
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

  /** The face of the target {@code item} was bound on, or null. */
  static @Nullable BlockFace face(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !BoundRedstoneTorch.hasItemData(item)) {
      return null;
    }
    BoundRedstoneTorch.Data data = BoundRedstoneTorch.getBinding(item);
    return data == null ? null : data.getFace();
  }

  static @Nullable Loc target(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !BoundRedstoneTorch.hasItemData(item)) {
      return null;
    }
    BoundRedstoneTorch.Data data = BoundRedstoneTorch.getBinding(item);
    return data == null ? null : data.getLocation();
  }
}
