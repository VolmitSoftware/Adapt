package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extra stores a recipe book click at a crafting table may fill ingredients from, after the inventory and before the
 * ender chest and nearby containers. Ingredients are only ever taken from a store.
 */
public final class CraftingRecipeSources {
  private static final Map<String, Source> SOURCES = new ConcurrentHashMap<>();

  private CraftingRecipeSources() {
  }

  /** A store for one player. */
  @FunctionalInterface
  public interface Source {
    /** The store's live contents for {@code player}, or null when they have none. */
    @Nullable InventoryRef inventory(PlayerRef player);
  }

  /** Adds {@code source} under {@code key}, replacing an earlier one with that key. */
  public static Subscription add(String key, Source source) {
    SOURCES.put(key, source);
    return () -> SOURCES.remove(key, source);
  }

  static List<InventoryRef> inventories(PlayerRef player) {
    List<InventoryRef> stores = new ArrayList<>();
    for (Source source : SOURCES.values()) {
      InventoryRef store = source.inventory(player);
      if (store != null) {
        stores.add(store);
      }
    }
    return stores;
  }
}
