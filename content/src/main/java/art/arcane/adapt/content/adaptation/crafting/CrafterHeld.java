package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Runs a pair's transient effect while a crafter holds an item they crafted themselves in the main hand, and removes it
 * when the item leaves the hand, the ability stops applying, or the crafter quits, dies or changes world. Hand changes
 * are read a tick after the held slot, the selected slot's stack, a hand swap, an inventory click or a drop. {@link #register} must be wired once.
 */
public final class CrafterHeld {
  private static final List<Tracker> TRACKERS = new CopyOnWriteArrayList<>();

  private CrafterHeld() {
  }

  /**
   * Calls {@code onHold} when a crafter for whom {@code owner} applies takes an item {@code item} accepts and that
   * carries their own crafter mark into the main hand, and {@code onRelease} once it no longer holds.
   */
  public static Subscription track(PairAbility<?> owner, Predicate<ItemRef> item, BiConsumer<PlayerRef, ItemRef> onHold,
                                   Consumer<PlayerRef> onRelease) {
    Tracker tracker = new Tracker(owner, item, onHold, onRelease, new ConcurrentHashMap<>());
    TRACKERS.add(tracker);
    return () -> {
      TRACKERS.remove(tracker);
      tracker.releaseAll();
    };
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Listener());
  }

  /** Applies or removes every tracked effect for the player's current main hand. */
  static void check(PlayerRef player) {
    for (Tracker tracker : TRACKERS) {
      tracker.check(player);
    }
  }

  static void release(PlayerRef player) {
    for (Tracker tracker : TRACKERS) {
      tracker.release(player.uuid());
    }
  }

  private static void later(PlayerRef player) {
    AdaptApi.scheduler().runEntity(player, () -> check(player), 1);
  }

  private record Tracker(PairAbility<?> owner, Predicate<ItemRef> item, BiConsumer<PlayerRef, ItemRef> onHold,
                         Consumer<PlayerRef> onRelease, Map<UUID, PlayerRef> holding) {
    void check(PlayerRef player) {
      ItemRef hand = player.isOnline() ? player.inventory().mainHand() : null;
      boolean holds = hand != null && !hand.isEmpty() && owner.getActiveLevel(player) > 0 && item.test(hand)
          && Forging.craftedBy(hand, player);
      if (holds && holding.putIfAbsent(player.uuid(), player) == null) {
        onHold.accept(player, hand);
      } else if (!holds) {
        release(player.uuid());
      }
    }

    void release(UUID player) {
      PlayerRef held = holding.remove(player);
      if (held != null) {
        onRelease.accept(held);
      }
    }

    void releaseAll() {
      for (UUID player : List.copyOf(holding.keySet())) {
        release(player);
      }
    }
  }

  /** The hand and lifecycle events that move a held item. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerItemHeldEvent e) {
      later(e.player());
    }

    /** A stack that lands in the selected slot by give, pickup or craft fires no held-slot change. */
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerInventorySlotChangeEvent e) {
      if (!TRACKERS.isEmpty() && e.slot() == e.player().inventory().heldSlot()) {
        later(e.player());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerSwapHandItemsEvent e) {
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(InventoryClickEvent e) {
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerDropItemEvent e) {
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerJoinEvent e) {
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerRespawnEvent e) {
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerChangedWorldEvent e) {
      release(e.player());
      later(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerDeathEvent e) {
      release(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerQuitEvent e) {
      release(e.player());
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      for (Tracker tracker : TRACKERS) {
        tracker.releaseAll();
      }
    }
  }
}
