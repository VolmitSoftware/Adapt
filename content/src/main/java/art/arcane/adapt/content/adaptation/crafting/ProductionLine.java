package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Mastery of Bulk Artisan, Provisioner and Crafting XP: a stack shift-clicked into a furnace splits across the
 * furnaces of its kind that touch it.
 */
public final class ProductionLine {
  public static final Id ID = Id.adapt("crafting/production_line");
  public static final List<Id> MEMBERS = List.of(CraftingBulkArtisan.ID, CraftingProvisioner.ID, CraftingXP.ID);
  private static final Set<InventoryKind> FURNACES = EnumSet.of(InventoryKind.FURNACE, InventoryKind.SMOKER, InventoryKind.BLAST_FURNACE);
  /** The input and fuel slots of a furnace, smoker or blast furnace; a shift-click lands in one of them. */
  private static final int[] LOADED_SLOTS = {0, 1};
  private static final List<BlockFace> TOUCHING = List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST,
      BlockFace.UP, BlockFace.DOWN);

  private ProductionLine() {
  }

  /** Whether {@code e} shift-clicks a stack from the player's own inventory into the furnace they have open. */
  public static boolean loads(InventoryClickEvent e) {
    ItemRef moved = e.currentItem();
    return FURNACES.contains(e.viewKind()) && e.clickedKind() == InventoryKind.PLAYER
        && e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY && moved != null && !moved.isEmpty();
  }

  /** The furnace's input and fuel stacks before vanilla moves the clicked stack in. */
  public static ItemRef[] before(InventoryRef furnace) {
    ItemRef[] held = new ItemRef[LOADED_SLOTS.length];
    for (int index = 0; index < LOADED_SLOTS.length; index++) {
      held[index] = furnace.item(LOADED_SLOTS[index]).copy();
    }
    return held;
  }

  /**
   * Moves what the click added to {@code furnace}'s input or fuel slot out to the touching furnaces of its kind, an
   * even share each across at most {@code furnaces} furnaces with the opened one, and returns how many items moved.
   */
  public static int split(PlayerRef player, BlockRef furnace, ItemRef[] before, int furnaces, @Nullable Adaptation<?> guard) {
    InventoryRef opened = furnace.blockInventory();
    if (opened == null || furnaces < 2) {
      return 0;
    }
    List<InventoryRef> line = line(player, furnace, furnaces, guard);
    int moved = 0;
    for (int index = 0; index < LOADED_SLOTS.length; index++) {
      moved += share(opened, line, LOADED_SLOTS[index], before[index]);
    }
    return moved;
  }

  private static int share(InventoryRef opened, List<InventoryRef> line, int slot, ItemRef before) {
    ItemRef now = opened.item(slot);
    if (now.isEmpty()) {
      return 0;
    }
    int added = now.amount() - (!before.isEmpty() && before.isSimilar(now) ? before.amount() : 0);
    List<InventoryRef> takers = new ArrayList<>();
    for (InventoryRef other : line) {
      ItemRef held = other.item(slot);
      if (held.isEmpty() || held.isSimilar(now) && held.amount() < limit(now, other)) {
        takers.add(other);
      }
    }
    int each = takers.isEmpty() ? 0 : added / (takers.size() + 1);
    int moved = 0;
    for (InventoryRef taker : takers) {
      ItemRef held = taker.item(slot);
      int had = held.isEmpty() ? 0 : held.amount();
      int give = Math.min(each, limit(now, taker) - had);
      if (give > 0) {
        taker.setItem(slot, now.copyWithAmount(had + give));
        moved += give;
      }
    }
    if (moved > 0) {
      opened.setItem(slot, now.copyWithAmount(now.amount() - moved));
    }
    return moved;
  }

  private static int limit(ItemRef stack, InventoryRef furnace) {
    return Math.min(stack.maxStackSize(), furnace.maxStackSize());
  }

  /**
   * The inventories of furnaces of the opened one's type that touch it or each other, nearest first, in loaded chunks the
   * player may open, until {@code furnaces} with the opened one.
   */
  private static List<InventoryRef> line(PlayerRef player, BlockRef first, int furnaces, @Nullable Adaptation<?> guard) {
    List<InventoryRef> line = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>(List.of(first));
    Deque<BlockRef> next = new ArrayDeque<>(List.of(first));
    while (!next.isEmpty() && line.size() < furnaces - 1) {
      BlockRef at = next.removeFirst();
      for (BlockRef touching : touching(at)) {
        if (line.size() >= furnaces - 1 || !seen.add(touching) || !touching.type().equals(first.type())
            || !first.world().isChunkLoaded(touching.x() >> 4, touching.z() >> 4)
            || !Workshop.mayOpen(player, List.of(touching), guard)) {
          continue;
        }
        InventoryRef slots = touching.blockInventory();
        if (slots != null) {
          line.add(slots);
          next.addLast(touching);
        }
      }
    }
    return line;
  }

  private static List<BlockRef> touching(BlockRef block) {
    List<BlockRef> touching = new ArrayList<>(TOUCHING.size());
    for (BlockFace face : TOUCHING) {
      touching.add(block.relative(face));
    }
    return touching;
  }
}
