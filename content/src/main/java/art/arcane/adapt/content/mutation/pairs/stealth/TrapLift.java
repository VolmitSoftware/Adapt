package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;

/** Lifting a trap Trap Sense outlines: the block is taken without its trigger running and handed over as its item. */
final class TrapLift {
  static final Set<String> WIRES = Set.of("tripwire", "tripwire_hook");
  static final Set<String> CHESTS = Set.of("trapped_chest");
  static final Set<String> SCULK = Set.of("sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker");
  private static final Map<String, String> ITEMS = Map.of("tripwire", "string");

  private TrapLift() {
  }

  /** Whether {@code type} is a pressure plate or tripwire part. */
  static boolean wireOrPlate(Id type) {
    return type != null && type.isMinecraft() && (WIRES.contains(type.path()) || type.path().endsWith("_pressure_plate"));
  }

  /** The item a lifted {@code type} gives back. */
  static Id item(Id type) {
    String path = ITEMS.get(type.path());
    return path == null ? type : Id.minecraft(path);
  }

  /** Whether the block holds no items, or is no container. */
  static boolean empty(BlockRef block) {
    InventoryRef container = block.container();
    if (container == null) {
      return true;
    }
    for (ItemRef slot : container.contents()) {
      if (slot != null && !slot.isEmpty()) {
        return false;
      }
    }
    return true;
  }

  /** Clears the block without updating its neighbours and gives its item to the player. */
  static void lift(PlayerRef player, BlockRef block) {
    Id type = block.type();
    block.setType(Id.minecraft("air"), false);
    ItemRef item = AdaptApi.platform().host().items().create(item(type));
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(block.center().position(), left);
    }
  }
}
