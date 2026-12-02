package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The ender chest side of the rift abilities that move items between the world, the inventory and the ender chest:
 * the Void Magnet a player pulls with and whole-stack moves in and out of their ender chest.
 */
public final class RiftEnderStash {
  private RiftEnderStash() {
  }

  /** A learned Void Magnet pull: its level, its radius and whether the player has it armed now. */
  public record Magnet(int level, double radius, boolean armed) {
  }

  /** The player's magnet, Pocket Realm's pull first and Void Magnet's otherwise, or null when neither is learned. */
  public static @Nullable Magnet magnet(PlayerRef player) {
    PocketRealm realm = PairAbility.owned(PocketRealm.ID, PocketRealm.class);
    int realmLevel = realm == null ? 0 : realm.getActiveLevel(player);
    if (realmLevel > 0) {
      return new Magnet(realmLevel, realm.getPullRadius(realmLevel),
          armed(player, realm.preference(player, RiftVoidMagnet.CONTROL)));
    }
    RiftVoidMagnet magnet = PairAbility.owned(RiftVoidMagnet.ID, RiftVoidMagnet.class);
    int level = magnet == null ? 0 : magnet.getActiveLevel(player);
    if (level <= 0) {
      return null;
    }
    return new Magnet(level, magnet.getRadius(level), armed(player, magnet.preference(player, RiftVoidMagnet.CONTROL)));
  }

  /** The player's magnet while it is armed, or null. */
  public static @Nullable Magnet armedMagnet(PlayerRef player) {
    Magnet magnet = magnet(player);
    return magnet != null && magnet.armed() ? magnet : null;
  }

  /** Puts all of {@code item} into the player's ender chest; false, moving nothing, when it does not all fit. */
  public static boolean store(PlayerRef player, ItemRef item) {
    InventoryRef chest = player.enderChest();
    if (room(chest, item) < item.amount()) {
      return false;
    }
    chest.addItem(item.copy());
    return true;
  }

  /** Takes one item that {@code accepts} out of the player's ender chest, or null when it holds none. */
  public static @Nullable ItemRef takeOne(PlayerRef player, Predicate<ItemRef> accepts) {
    InventoryRef chest = player.enderChest();
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef stack = chest.item(slot);
      if (stack == null || stack.isEmpty() || stack.type().isAir() || stack.amount() <= 0 || !accepts.test(stack)) {
        continue;
      }
      ItemRef taken = stack.copyWithAmount(1);
      if (stack.amount() <= 1) {
        chest.clear(slot);
      } else {
        chest.setItem(slot, stack.copyWithAmount(stack.amount() - 1));
      }
      return taken;
    }
    return null;
  }

  private static int room(InventoryRef inventory, ItemRef item) {
    int limit = Math.max(1, Math.min(item.maxStackSize(), inventory.maxStackSize()));
    int room = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || stack.isEmpty() || stack.type().isAir() || stack.amount() <= 0) {
        room += limit;
      } else if (stack.isSimilar(item)) {
        room += Math.max(0, limit - stack.amount());
      }
    }
    return room;
  }

  private static boolean armed(PlayerRef player, RiftVoidMagnet.Control control) {
    return RiftVoidMagnet.held(player) || control == RiftVoidMagnet.Control.ARMED;
  }
}
