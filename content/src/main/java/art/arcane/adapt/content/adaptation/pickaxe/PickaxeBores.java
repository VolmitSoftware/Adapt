package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** The face cells each Tunnel Bore and Earthshaker bore broke, handed to the abilities that build on bores. */
public final class PickaxeBores {
  private static final Map<Id, BiConsumer<PlayerRef, List<BlockRef>>> LISTENERS = new ConcurrentHashMap<>();

  private PickaxeBores() {
  }

  /** Hears every bore's broken face cells under {@code key}; a later call with the same key replaces it. */
  public static void onBatch(Id key, BiConsumer<PlayerRef, List<BlockRef>> listener) {
    LISTENERS.put(key, listener);
  }

  /** Stops the listener under {@code key}. */
  public static void remove(Id key) {
    LISTENERS.remove(key);
  }

  /** Hands a finished bore's broken cells to every listener; nothing for an empty bore. */
  public static void fire(PlayerRef player, List<BlockRef> broken) {
    if (broken.isEmpty()) {
      return;
    }
    List<BlockRef> cells = List.copyOf(broken);
    for (BiConsumer<PlayerRef, List<BlockRef>> listener : LISTENERS.values()) {
      listener.accept(player, cells);
    }
  }
}
