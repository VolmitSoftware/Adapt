package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Items an ability lifts out of a player's inventory for a while and hands back when it ends. What is held is written
 * to the player's data as it changes, so items held through a crash come back on the next join. Held items return on
 * quit and when Adapt stops, and drop where the player dies. Nothing is ever handed back that was not taken.
 * {@link #register} must be wired once.
 */
public final class HeldItems {
  private static final DataKey<byte[]> JOURNAL = DataKey.adapt("held_items", DataCodecs.BYTE_ARRAY);
  private static final Map<UUID, List<Escrow>> LIVE = new ConcurrentHashMap<>();

  private HeldItems() {
  }

  /**
   * Takes as much of each of {@code items} as the inventory holds, matched by type and data, and returns the escrow
   * holding what was taken for {@code source}.
   */
  public static Escrow take(PlayerRef owner, List<ItemRef> items, Id source) {
    List<ItemRef> taken = new ArrayList<>();
    for (ItemRef item : items) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      int removed = owner.inventory().removeSimilar(item, item.amount());
      if (removed > 0) {
        taken.add(item.copyWithAmount(removed));
      }
    }
    Escrow escrow = new Escrow(owner, source, taken);
    if (!taken.isEmpty()) {
      LIVE.computeIfAbsent(owner.uuid(), (UUID id) -> new CopyOnWriteArrayList<>()).add(escrow);
      journal(owner);
    }
    return escrow;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Listener());
  }

  private static void journal(PlayerRef player) {
    List<ItemRef> held = new ArrayList<>();
    for (Escrow escrow : LIVE.getOrDefault(player.uuid(), List.of())) {
      held.addAll(escrow.items);
    }
    if (held.isEmpty()) {
      player.data().remove(JOURNAL);
    } else {
      player.data().set(JOURNAL, items().serializeItems(held));
    }
  }

  private static void ended(Escrow escrow) {
    List<Escrow> live = LIVE.get(escrow.owner.uuid());
    if (live != null) {
      live.remove(escrow);
      if (live.isEmpty()) {
        LIVE.remove(escrow.owner.uuid(), live);
      }
    }
    journal(escrow.owner);
  }

  /** Hands back what a crash left in the player's journal. */
  static void recover(PlayerRef player) {
    byte[] journal = player.data().get(JOURNAL);
    if (journal == null || LIVE.containsKey(player.uuid())) {
      return;
    }
    List<ItemRef> held;
    try {
      held = items().deserializeItems(journal);
    } catch (IllegalStateException unreadable) {
      return;
    }
    player.data().remove(JOURNAL);
    give(player, held);
  }

  private static void give(PlayerRef player, List<ItemRef> items) {
    for (ItemRef item : items) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      for (ItemRef leftover : player.inventory().addItem(item.copy())) {
        if (leftover != null && !leftover.isEmpty()) {
          player.world().dropItemNaturally(player.location().position(), leftover);
        }
      }
    }
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  /** What one ability holds for one player. */
  public static final class Escrow {
    private final PlayerRef owner;
    private final Id source;
    private final List<ItemRef> items;
    private boolean ended;

    private Escrow(PlayerRef owner, Id source, List<ItemRef> items) {
      this.owner = owner;
      this.source = source;
      this.items = new ArrayList<>(items);
    }

    public Id source() {
      return source;
    }

    /** Copies of what is held now. */
    public synchronized List<ItemRef> items() {
      List<ItemRef> copies = new ArrayList<>(items.size());
      for (ItemRef item : items) {
        copies.add(item.copy());
      }
      return copies;
    }

    /** Destroys up to {@code amount} held items similar to {@code item}; returns how many were destroyed. */
    public synchronized int crumble(ItemRef item, int amount) {
      int destroyed = 0;
      for (int index = items.size() - 1; index >= 0 && destroyed < amount && !ended; index--) {
        ItemRef held = items.get(index);
        if (!held.isSimilar(item)) {
          continue;
        }
        int used = Math.min(amount - destroyed, held.amount());
        if (used == held.amount()) {
          items.remove(index);
        } else {
          items.set(index, held.copyWithAmount(held.amount() - used));
        }
        destroyed += used;
      }
      if (destroyed > 0) {
        journal(owner);
      }
      return destroyed;
    }

    /** Hands back everything still held. Later calls do nothing. */
    public void giveBack() {
      List<ItemRef> back = finish();
      if (back != null) {
        give(owner, back);
      }
    }

    void drop() {
      List<ItemRef> dropped = finish();
      if (dropped == null) {
        return;
      }
      for (ItemRef item : dropped) {
        owner.world().dropItemNaturally(owner.location().position(), item);
      }
    }

    private synchronized List<ItemRef> finish() {
      if (ended) {
        return null;
      }
      ended = true;
      List<ItemRef> held = new ArrayList<>(items);
      items.clear();
      ended(this);
      return held;
    }
  }

  /** Returns or drops held items as the player leaves, dies or joins after a crash. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerJoinEvent e) {
      recover(e.player());
    }

    @Handle(priority = EventPriority.LOWEST)
    public void on(PlayerDeathEvent e) {
      for (Escrow escrow : List.copyOf(LIVE.getOrDefault(e.player().uuid(), List.of()))) {
        escrow.drop();
      }
    }

    @Handle(priority = EventPriority.LOWEST)
    public void on(PlayerQuitEvent e) {
      for (Escrow escrow : List.copyOf(LIVE.getOrDefault(e.player().uuid(), List.of()))) {
        escrow.giveBack();
      }
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      for (List<Escrow> live : List.copyOf(LIVE.values())) {
        for (Escrow escrow : List.copyOf(live)) {
          escrow.giveBack();
        }
      }
    }
  }
}
