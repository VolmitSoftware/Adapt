package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import static art.arcane.adapt.bukkit.event.BukkitEventMaps.player;

/**
 * Spigot fires no slot-change event, so a stack that lands in the selected slot or the off hand without a held-slot
 * change is found here. An event that can move one schedules a single comparison of the player's two hand stacks
 * against the last ones seen, a tick later, and each difference is posted as the core slot change Paper posts. Registered
 * only without Paper, and idle while nothing listens for slot changes. Spigot fires all of these on the main thread.
 */
final class HeldStackWatch implements Listener {
  static final int OFF_HAND_SLOT = 40;
  private static final int HOTBAR_RAW_START = 36;
  private static final int OFF_HAND_RAW = 45;

  private final AdaptEventBus bus;
  private final Supplier<AdaptScheduler> scheduler;
  private final Supplier<Collection<? extends Player>> online;
  private final Map<Player, Hands> seen = new WeakHashMap<>();
  private final Set<Player> pending = Collections.newSetFromMap(new WeakHashMap<>());

  HeldStackWatch(AdaptEventBus bus, Supplier<AdaptScheduler> scheduler, Supplier<Collection<? extends Player>> online) {
    this.bus = bus;
    this.scheduler = scheduler;
    this.online = online;
  }

  /** Crafts and creative clicks are click subclasses, so this sees them too. */
  @EventHandler(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    if (e.getWhoClicked() instanceof Player player) {
      watch(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(InventoryDragEvent e) {
    if (e.getWhoClicked() instanceof Player player) {
      watch(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    if (e.getEntity() instanceof Player player) {
      watch(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerBucketEmptyEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerBucketFillEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    if (e.getEntity().getShooter() instanceof Player player) {
      watch(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.getEntity() instanceof Player player) {
      watch(player);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    watch(e.getEntity());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent e) {
    watch(e.getPlayer());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    watch(e.getPlayer());
  }

  /** A command such as /give can fill anyone's hand, so it checks every online player once. */
  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerCommandPreprocessEvent e) {
    watchEveryone();
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(ServerCommandEvent e) {
    watchEveryone();
  }

  private void watchEveryone() {
    if (listened()) {
      for (Player player : online.get()) {
        watch(player);
      }
    }
  }

  private boolean listened() {
    return bus.priorityMask(PlayerInventorySlotChangeEvent.class) != 0;
  }

  /**
   * Records the hands as they are now if nothing was seen yet, and schedules one comparison for the next tick. Events
   * fire before most changes land, so that first record is the stack the change replaces.
   */
  void watch(Player player) {
    if (!listened()) {
      return;
    }
    seen.computeIfAbsent(player, Hands::of);
    if (pending.add(player) && !scheduler.get().runGlobal(() -> compare(player), 1L)) {
      pending.remove(player);
    }
  }

  /** Posts a slot change for each hand that differs from the last seen stack. A new held slot is the held event's job. */
  void compare(Player player) {
    pending.remove(player);
    Hands last = seen.get(player);
    if (last == null) {
      return;
    }
    if (!player.isOnline()) {
      seen.remove(player);
      return;
    }
    Hands now = Hands.of(player);
    seen.put(player, now);
    if (now.held() == last.held() && !same(last.main(), now.main())) {
      post(player, HOTBAR_RAW_START + now.held(), now.held(), last.main(), now.main());
    }
    if (!same(last.off(), now.off())) {
      post(player, OFF_HAND_RAW, OFF_HAND_SLOT, last.off(), now.off());
    }
  }

  private void post(Player player, int rawSlot, int slot, ItemStack before, ItemStack after) {
    bus.post(new PlayerInventorySlotChangeEvent(player(player), rawSlot, slot, GapEventMaps.itemOrEmpty(before),
        GapEventMaps.itemOrEmpty(after)));
  }

  static boolean same(ItemStack before, ItemStack after) {
    return empty(before) ? empty(after) : !empty(after) && Objects.equals(before, after);
  }

  private static boolean empty(ItemStack stack) {
    return stack == null || stack.getType() == Material.AIR || stack.getAmount() <= 0;
  }

  /** Copies of the selected and off-hand stacks, so later edits to the live stacks do not change them. */
  private record Hands(int held, ItemStack main, ItemStack off) {
    static Hands of(Player player) {
      PlayerInventory inventory = player.getInventory();
      int held = inventory.getHeldItemSlot();
      return new Hands(held, copy(inventory.getItem(held)), copy(inventory.getItemInOffHand()));
    }

    private static ItemStack copy(ItemStack stack) {
      return stack == null ? null : stack.clone();
    }
  }
}
