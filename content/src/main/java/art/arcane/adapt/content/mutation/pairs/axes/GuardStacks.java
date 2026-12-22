package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The blocked damage Axe and Board keeps in a player's axe until their next axe swing. The store empties when its
 * window runs out after the last block, counted in server ticks.
 */
final class GuardStacks {
  private static final Map<UUID, Held> STORES = new ConcurrentHashMap<>();

  private GuardStacks() {
  }

  /** Damage the player has stored now; 0 once the window after their last block has passed. */
  static double held(PlayerRef player) {
    Held held = STORES.get(player.uuid());
    if (held == null) {
      return 0D;
    }
    if (held.untilTick() < AdaptApi.clock().tick()) {
      STORES.remove(player.uuid(), held);
      return 0D;
    }
    return held.amount();
  }

  /** Adds {@code amount}, at most {@code cap} in all, and restarts the window; the amount stored after. */
  static double store(PlayerRef player, double amount, double cap, long windowTicks) {
    double next = Math.min(cap, held(player) + Math.max(0D, amount));
    STORES.put(player.uuid(), new Held(next, AdaptApi.clock().tick() + windowTicks));
    return next;
  }

  /** Takes the whole store; the amount taken. */
  static double spend(PlayerRef player) {
    double held = held(player);
    STORES.remove(player.uuid());
    return held;
  }

  static void forget(UUID player) {
    STORES.remove(player);
  }

  static void clear() {
    STORES.clear();
  }

  private record Held(double amount, long untilTick) {
  }
}
