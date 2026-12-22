package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.engine.ComponentPort;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BonusBlockBreaks {
  private static final ThreadLocal<UUID> ACTIVE_PLAYER = new ThreadLocal<>();
  private static final ThreadLocal<Catch> CATCHING = new ThreadLocal<>();
  private static final ThreadLocal<Catch> COLLECTING = new ThreadLocal<>();

  public static boolean isActive(PlayerRef player) {
    UUID active = ACTIVE_PLAYER.get();
    return active != null && player != null && active.equals(player.uuid());
  }

  /**
   * Breaks the block as the player through the platform break event, so protection, loggers and drops all see a normal
   * break, then charges {@code durabilityCost} to the main hand. Mutation Triggers ignore the break.
   */
  public static boolean breakBlock(PlayerRef player, BlockRef block, int durabilityCost) {
    AdaptCore core = AdaptCore.current();
    if (core == null || player == null || block == null) {
      return false;
    }
    boolean broken = attempt(core, player, block, null);
    if (broken && durabilityCost > 0) {
      AdaptPorts.get(ComponentPort.class, ComponentPort.NONE).damageItem(player, EquipmentSlot.MAIN_HAND, durabilityCost);
    }
    return broken;
  }

  /**
   * Breaks the block as the player with {@code tool} in the main hand for the break, so the platform reads its
   * enchantments for the drops, then puts the hand back and charges {@code durabilityCost} to {@code tool}, stopping
   * at 1 durability left.
   */
  public static boolean breakBlockWith(PlayerRef player, BlockRef block, ItemRef tool, int durabilityCost,
                                       BonusBreaks.Drops drops) {
    AdaptCore core = AdaptCore.current();
    if (core == null || player == null || block == null || tool == null || drops == null) {
      return false;
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.mainHand();
    boolean inHand = sameStack(held, tool);
    ItemRef restore = inHand ? null : held.copy();
    Catch caught = drops == BonusBreaks.Drops.WORLD ? null : new Catch(player.uuid());
    boolean broken;
    if (!inHand) {
      inventory.setMainHand(tool);
    }
    try {
      broken = attempt(core, player, block, caught);
    } finally {
      if (!inHand) {
        inventory.setMainHand(restore);
      }
    }
    if (!broken) {
      return false;
    }
    if (inHand) {
      ItemRef hand = inventory.mainHand();
      if (durabilityCost > 0) {
        ItemWear.setDamage(player, inventory.heldSlot(), hand.damage() + durabilityCost);
      }
      int worn = inventory.mainHand().damage();
      if (tool.damage() != worn) {
        tool.setDamage(worn);
      }
    } else {
      charge(tool, durabilityCost);
    }
    if (caught != null) {
      deliver(player, block, caught.items, drops);
    }
    return true;
  }

  /** Runs {@code breaks} and returns the drops of every {@code RETURN} break it made for the player. */
  public static List<ItemRef> collectDrops(PlayerRef player, Runnable breaks) {
    if (player == null || breaks == null) {
      return List.of();
    }
    Catch previous = COLLECTING.get();
    Catch collected = new Catch(player.uuid());
    COLLECTING.set(collected);
    try {
      breaks.run();
    } finally {
      restore(COLLECTING, previous);
    }
    return List.copyOf(collected.items);
  }

  /** Charges {@code cost} to the item without breaking it; true when the damage changed. */
  static boolean charge(ItemRef item, int cost) {
    if (cost <= 0 || item == null || item.isEmpty() || item.isUnbreakable() || item.maxDamage() <= 0) {
      return false;
    }
    int room = item.maxDamage() - 1 - item.damage();
    int charged = Math.min(cost, room);
    if (charged <= 0) {
      return false;
    }
    item.setDamage(item.damage() + charged);
    return true;
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void onItemDamage(PlayerItemDamageEvent event) {
    if (isActive(event.player())) {
      event.setCancelled(true);
    }
  }

  /** Takes the drops of a catching break after every other drop handler changed them (smelting, Motherlode). */
  @Handle(priority = EventPriority.HIGHEST)
  public void onDrops(BlockDropItemEvent event) {
    Catch caught = CATCHING.get();
    if (caught == null || event.player() == null || !caught.player.equals(event.player().uuid())) {
      return;
    }
    for (ItemEntityRef entity : event.items()) {
      ItemRef item = entity.item();
      if (item != null && !item.isEmpty()) {
        caught.items.add(item.copy());
      }
      entity.remove();
    }
    event.items().clear();
  }

  private static boolean attempt(AdaptCore core, PlayerRef player, BlockRef block, Catch caught) {
    UUID previousPlayer = ACTIVE_PLAYER.get();
    Catch previousCatch = CATCHING.get();
    ACTIVE_PLAYER.set(player.uuid());
    if (caught != null) {
      CATCHING.set(caught);
    } else {
      CATCHING.remove();
    }
    try {
      return core.getPlatform().protection().attemptBreak(player, block);
    } finally {
      restore(ACTIVE_PLAYER, previousPlayer);
      restore(CATCHING, previousCatch);
    }
  }

  private static void deliver(PlayerRef player, BlockRef block, List<ItemRef> items, BonusBreaks.Drops drops) {
    Catch collecting = COLLECTING.get();
    if (drops == BonusBreaks.Drops.RETURN && collecting != null && collecting.player.equals(player.uuid())) {
      collecting.items.addAll(items);
      return;
    }
    for (ItemRef item : items) {
      if (drops == BonusBreaks.Drops.INVENTORY) {
        for (ItemRef left : player.inventory().addItem(item)) {
          if (left != null && !left.isEmpty()) {
            player.world().dropItemNaturally(player.location().position(), left);
          }
        }
      } else {
        block.world().dropItemNaturally(block.center().position(), item);
      }
    }
  }

  private static boolean sameStack(ItemRef held, ItemRef tool) {
    return held == tool || (held != null && !held.isEmpty() && held.isSimilar(tool) && held.amount() == tool.amount()
        && held.damage() == tool.damage());
  }

  private static <T> void restore(ThreadLocal<T> local, T previous) {
    if (previous == null) {
      local.remove();
    } else {
      local.set(previous);
    }
  }

  private static final class Catch {
    private final UUID player;
    private final List<ItemRef> items = new ArrayList<>();

    private Catch(UUID player) {
      this.player = player;
    }
  }
}
