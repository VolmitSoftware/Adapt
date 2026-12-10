/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.util.common.plugin;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.bukkit.event.BukkitEventBridge;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.volmlib.util.event.ProtectionProbe;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredListener;

import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class ProtectionEventProbe {
  private static final String ATTEMPT_PICKUP_EVENT = "org.bukkit.event.player.PlayerAttemptPickupItemEvent";
  private static final Constructor<? extends Event> ATTEMPT_PICKUP_CONSTRUCTOR =
      resolveAttemptPickupConstructor();
  private static final Set<Event> ACTIVE_PROBES = ConcurrentHashMap.newKeySet();

  private ProtectionEventProbe() {
  }

  /**
   * Asks every listener below MONITOR about an action that is not happening: MONITOR listeners only observe outcomes,
   * so reward and logging plugins there never see a probe.
   */
  public static void probe(Event event) {
    boolean owner = ACTIVE_PROBES.add(event);
    try {
      for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
        if (listener.getPriority() == EventPriority.MONITOR || !listener.getPlugin().isEnabled()) {
          continue;
        }
        try {
          listener.callEvent(event);
        } catch (EventException | RuntimeException failure) {
          Adapt.error("Could not pass protection probe " + event.getEventName() + " to "
              + listener.getPlugin().getName(), failure);
        }
      }
    } finally {
      if (owner) {
        ACTIVE_PROBES.remove(event);
        BukkitEventBridge.endDispatch(event);
      }
    }
  }

  /**
   * Fires an event for an action that does happen to every listener, MONITOR included, while Adapt's own skills
   * skip it.
   */
  public static void announce(Event event) {
    boolean owner = ACTIVE_PROBES.add(event);
    try {
      Bukkit.getPluginManager().callEvent(event);
    } finally {
      if (owner) {
        ACTIVE_PROBES.remove(event);
      }
    }
  }

  public static boolean isActive(Event event) {
    return ProtectionProbe.isProbe(event) || ACTIVE_PROBES.contains(event);
  }

  public static boolean attemptBlockUse(Player player, Block block) {
    return attemptBlockUse(player, block, EquipmentSlot.HAND);
  }

  public static boolean attemptBlockUse(Player player, Block block, EquipmentSlot hand) {
    if (!canAttemptBlockAction(player, block) || insideSpawnProtection(player, block)) {
      return false;
    }
    PlayerInteractEvent event = ProtectionProbe.blockInteract(player, block, hand);
    probe(event);
    return event.useInteractedBlock() != Event.Result.DENY;
  }

  public static boolean attemptEntityInteract(Player player, Entity entity) {
    if (!player.isOnline() || !entity.isValid() || player.getWorld() != entity.getWorld()) {
      return false;
    }
    PlayerInteractEntityEvent event = ProtectionProbe.entityInteract(player, entity);
    probe(event);
    return !event.isCancelled();
  }

  public static boolean attemptBlockBreak(Player player, Block block) {
    if (!canAttemptBlockAction(player, block) || player.getWorld() != block.getWorld()
        || insideSpawnProtection(player, block)) {
      return false;
    }

    return player.breakBlock(block);
  }

  public static boolean attemptBlockBreakProbe(Player player, Block block) {
    if (!canAttemptBlockAction(player, block) || player.getWorld() != block.getWorld()
        || insideSpawnProtection(player, block)) {
      return false;
    }

    BlockBreakEvent event = ProtectionProbe.blockBreak(player, block);
    probe(event);
    return !event.isCancelled();
  }

  public static boolean attemptBlockPlaceProbe(Player player, Block block) {
    if (!canAttemptBlockAction(player, block) || player.getWorld() != block.getWorld()
        || insideSpawnProtection(player, block)) {
      return false;
    }

    BlockPlaceEvent event = ProtectionProbe.blockPlace(player, block, EquipmentSlot.HAND);
    probe(event);
    return !event.isCancelled() && event.canBuild();
  }

  @SuppressWarnings("deprecation")
  public static boolean attemptItemPickup(Player player, Item item, int remaining) {
    return attemptItemPickup(player, item, remaining, null, true);
  }

  public static boolean attemptEntityItemPickup(LivingEntity entity, Item item, int remaining) {
    if (!J.isOwnedByCurrentRegion(item) || !item.isValid() || item.isDead() || entity.getWorld() != item.getWorld()) {
      return false;
    }
    ItemStack stack = item.getItemStack();
    if (stack == null || stack.getType() == Material.AIR || stack.getAmount() <= 0) {
      return false;
    }
    int normalizedRemaining = Math.min(stack.getAmount(), Math.max(0, remaining));
    if (normalizedRemaining >= stack.getAmount()) {
      return false;
    }
    ItemStack original = stack.clone();
    ItemStack visible = original.clone();
    visible.setAmount(original.getAmount() - normalizedRemaining);
    item.setItemStack(visible);
    try {
      EntityPickupItemEvent event = new EntityPickupItemEvent(entity, item, normalizedRemaining);
      probe(event);
      return !event.isCancelled();
    } finally {
      restorePickupStack(item, visible, original, true);
    }
  }

  @SuppressWarnings("deprecation")
  public static boolean attemptBlockDropPickup(Player player, Item item, int remaining, Location source) {
    return attemptItemPickup(player, item, remaining, source, false);
  }

  @SuppressWarnings("deprecation")
  private static boolean attemptItemPickup(Player player, Item item, int remaining, Location source,
                                           boolean requireLiveEntity) {
    if (!isPickupContextValid(player, item, source, requireLiveEntity)) {
      return false;
    }

    ItemStack stack = item.getItemStack();
    if (stack == null || stack.getType() == Material.AIR || stack.getAmount() <= 0) {
      return false;
    }

    int normalizedRemaining = Math.min(stack.getAmount(), Math.max(0, remaining));
    if (!dispatchAttemptPickup(player, item, normalizedRemaining)
        || normalizedRemaining >= stack.getAmount()) {
      return false;
    }

    ItemStack original = stack.clone();
    ItemStack visible = original.clone();
    visible.setAmount(original.getAmount() - normalizedRemaining);
    item.setItemStack(visible);
    try {
      PlayerPickupItemEvent playerEvent = new PlayerPickupItemEvent(player, item, normalizedRemaining);
      playerEvent.setCancelled(!player.getCanPickupItems());
      probe(playerEvent);
      if (playerEvent.isCancelled()) {
        return false;
      }

      EntityPickupItemEvent entityEvent = new EntityPickupItemEvent(player, item, normalizedRemaining);
      entityEvent.setCancelled(!player.getCanPickupItems());
      probe(entityEvent);
      return !entityEvent.isCancelled();
    } finally {
      restorePickupStack(item, visible, original, requireLiveEntity);
    }
  }

  public static int remainingAfterPickup(Inventory inventory, ItemStack stack) {
    int remaining = stack.getAmount();
    int maxStackSize = Math.min(stack.getMaxStackSize(), inventory.getMaxStackSize());
    for (ItemStack slot : inventory.getStorageContents()) {
      if (slot == null || slot.getType() == Material.AIR) {
        remaining -= maxStackSize;
      } else if (slot.isSimilar(stack)) {
        remaining -= Math.max(0, maxStackSize - slot.getAmount());
      }
      if (remaining <= 0) {
        return 0;
      }
    }
    return remaining;
  }

  /**
   * Vanilla spawn protection, which {@link Player#breakBlock(Block)} and synthetic events both skip: in the main world,
   * once anyone is op, a non-op player may not break, place or use within the spawn radius.
   */
  public static boolean insideSpawnProtection(Player player, Block block) {
    int radius = Bukkit.getSpawnRadius();
    if (radius <= 0 || player.isOp()) {
      return false;
    }
    World world = block.getWorld();
    List<World> worlds = Bukkit.getWorlds();
    if (world == null || worlds.isEmpty() || !worlds.get(0).equals(world)) {
      return false;
    }
    Location spawn = world.getSpawnLocation();
    int distance = Math.max(Math.abs(block.getX() - spawn.getBlockX()), Math.abs(block.getZ() - spawn.getBlockZ()));
    return distance <= radius && !Bukkit.getOperators().isEmpty();
  }

  private static boolean canAttemptBlockAction(Player player, Block block) {
    if (J.isFoliaThreading()) {
      if (!J.isOwnedByCurrentRegion(player) || !J.isOwnedByCurrentRegion(block.getLocation())) {
        return false;
      }
      return player.isOnline() && player.getWorld() == block.getWorld();
    }
    return player.isOnline();
  }

  private static boolean dispatchAttemptPickup(Player player, Item item, int remaining) {
    if (ATTEMPT_PICKUP_CONSTRUCTOR == null) {
      return true;
    }
    try {
      Event event = ATTEMPT_PICKUP_CONSTRUCTOR.newInstance(player, item, remaining);
      probe(event);
      return !(event instanceof Cancellable cancellable) || !cancellable.isCancelled();
    } catch (ReflectiveOperationException error) {
      Adapt.error(error);
      return false;
    }
  }

  private static Constructor<? extends Event> resolveAttemptPickupConstructor() {
    try {
      Class<? extends Event> eventType = Class.forName(ATTEMPT_PICKUP_EVENT).asSubclass(Event.class);
      return eventType.getConstructor(Player.class, Item.class, int.class);
    } catch (ReflectiveOperationException | LinkageError absent) {
      return null;
    }
  }

  private static boolean isPickupContextValid(Player player, Item item, Location source,
                                              boolean requireLiveEntity) {
    if (J.isFoliaThreading()
        && (!J.isOwnedByCurrentRegion(player)
        || (requireLiveEntity
        ? !J.isOwnedByCurrentRegion(item)
        : source == null || !J.isOwnedByCurrentRegion(source)))) {
      return false;
    }
    if (!player.isOnline()
        || item.isDead()
        || (requireLiveEntity && !item.isValid())
        || player.getWorld() != item.getWorld()
        || (!requireLiveEntity && (source == null || source.getWorld() != item.getWorld()))) {
      return false;
    }
    return true;
  }

  private static void restorePickupStack(Item item, ItemStack visible, ItemStack original,
                                         boolean requireLiveEntity) {
    if (item.isDead() || (requireLiveEntity && !item.isValid())) {
      return;
    }
    ItemStack current = item.getItemStack();
    if (current != null && current.isSimilar(visible) && current.getAmount() == visible.getAmount()) {
      item.setItemStack(original);
    }
  }
}
