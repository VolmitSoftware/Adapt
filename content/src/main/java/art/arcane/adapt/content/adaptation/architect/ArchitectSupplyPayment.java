package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

import org.jetbrains.annotations.Nullable;

/**
 * Pays a build batch from the player's hands and inventory, then from the bundles, backpacks and shulker boxes they
 * carry: a stack pulled out of a container goes into the inventory and the batch takes from it. Sources added with
 * {@link #addSource} are asked last, and what they supplied goes back to them.
 */
public final class ArchitectSupplyPayment implements BuildPayment {
  private final PlayerRef player;
  private final BuildPayment hands;
  private record Source(BiFunction<PlayerRef, ItemRef, @Nullable BuildPayment> payment, boolean keepsPattern) {
  }

  private static final Map<Id, Source> SOURCES = new ConcurrentHashMap<>();
  private static final int STORAGE_SLOTS = 36;
  private final ArchitectSupplyLine supply;
  private final Map<ItemRef, BuildPayment> fromSources = new IdentityHashMap<>();

  /** {@code supply} null pays from hands and inventory, then the added sources. */
  public ArchitectSupplyPayment(PlayerRef player, @Nullable ArchitectSupplyLine supply) {
    this.player = player;
    this.hands = BuildPayment.player(player);
    this.supply = supply;
  }

  @Override
  public @Nullable ItemRef take(ItemRef unit) {
    Hand pattern = pattern(unit);
    ItemRef taken = pattern == null ? hands.take(unit) : takeSpare(unit, pattern);
    if (taken != null) {
      return taken;
    }
    ItemRef pulled = supply == null ? null : supply.pullFromContainers(player, unit);
    if (pulled != null && !pulled.isEmpty()) {
      ItemRef one = pulled.copyWithAmount(1);
      pulled.setAmount(pulled.amount() - 1);
      if (pulled.amount() > 0) {
        BuildPayment.give(player, List.of(pulled));
      }
      return one;
    }
    ItemRef supplied = takeFromSources(unit);
    return supplied == null && pattern != null ? hands.take(unit) : supplied;
  }

  /** Preserve the actual pattern item and its components while another source can pay. */
  private @Nullable Hand pattern(ItemRef unit) {
    PlayerInventoryRef inventory = player.inventory();
    Hand hand = matches(inventory.mainHand(), unit) ? Hand.MAIN_HAND : Hand.OFF_HAND;
    ItemRef held = inventory.hand(hand);
    if (!matches(held, unit) || held.amount() != 1) {
      return null;
    }
    for (Source source : SOURCES.values()) {
      if (source.keepsPattern() && source.payment().apply(player, unit) != null) {
        return hand;
      }
    }
    return null;
  }

  private static boolean matches(@Nullable ItemRef item, ItemRef unit) {
    return item != null && !item.isEmpty() && item.isSimilar(unit);
  }

  private @Nullable ItemRef takeSpare(ItemRef unit, Hand pattern) {
    PlayerInventoryRef inventory = player.inventory();
    if (pattern == Hand.MAIN_HAND && matches(inventory.offHand(), unit)) {
      ItemRef stack = inventory.offHand();
      ItemRef one = stack.copyWithAmount(1);
      stack.setAmount(stack.amount() - 1);
      inventory.setOffHand(stack);
      return one;
    }
    for (int slot = 0; slot < Math.min(STORAGE_SLOTS, inventory.size()); slot++) {
      if (slot == inventory.heldSlot()) {
        continue;
      }
      ItemRef stack = inventory.item(slot);
      if (matches(stack, unit)) {
        ItemRef one = stack.copyWithAmount(1);
        stack.setAmount(stack.amount() - 1);
        inventory.setItem(slot, stack);
        return one;
      }
    }
    return null;
  }

  private @Nullable ItemRef takeFromSources(ItemRef unit) {
    for (Source source : SOURCES.values()) {
      BuildPayment payment = source.payment().apply(player, unit);
      ItemRef taken = payment == null ? null : payment.take(unit);
      if (taken != null) {
        synchronized (fromSources) {
          fromSources.put(taken, payment);
        }
        return taken;
      }
    }
    return null;
  }

  @Override
  public boolean refundOnUndo(ItemRef taken) {
    BuildPayment source;
    synchronized (fromSources) {
      source = fromSources.remove(taken);
    }
    return source == null || source.refundOnUndo(taken);
  }

  @Override
  public void giveBack(ItemRef taken) {
    BuildPayment source;
    synchronized (fromSources) {
      source = fromSources.remove(taken);
    }
    if (source != null) {
      source.giveBack(taken);
      return;
    }
    hands.giveBack(taken);
  }

  /**
   * Adds a payment source asked after hands, inventory and carried containers by every Architect build that pays
   * through this class; {@code key} replaces an earlier source under the same key. The source returns the payment for
   * a player and unit, or null when it has nothing for them, and gets back whatever it supplied and was not placed.
   */
  public static void addSource(Id key, BiFunction<PlayerRef, ItemRef, @Nullable BuildPayment> source) {
    SOURCES.put(key, new Source(source, false));
  }

  /** As {@link #addSource}, but try to preserve the last held pattern when this source is available. */
  public static void addPatternSource(Id key, BiFunction<PlayerRef, ItemRef, @Nullable BuildPayment> source) {
    SOURCES.put(key, new Source(source, true));
  }

  /** Drops the source added under {@code key}. */
  public static void removeSource(Id key) {
    SOURCES.remove(key);
  }
}
