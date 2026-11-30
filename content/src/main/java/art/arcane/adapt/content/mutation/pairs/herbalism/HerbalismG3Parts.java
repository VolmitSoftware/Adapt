package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;

/** What the Herbalism abilities of the second group share: meals and the food Hungry Shield takes. */
final class HerbalismG3Parts {
  /** Ticks after eating by which the meal and Iron Stomach's second helping have landed. */
  static final long MEAL_SETTLE_TICKS = 2L;

  private HerbalismG3Parts() {
  }

  /** After the meal settles, hands {@code then} the food points it restored when above 0. */
  static void afterMeal(PlayerRef player, IntConsumer then) {
    int before = player.foodLevel();
    AdaptApi.scheduler().runEntity(player, () -> {
      int restored = player.foodLevel() - before;
      if (restored > 0) {
        then.accept(restored);
      }
    }, MEAL_SETTLE_TICKS);
  }

  /** Whether the player can pay {@code cost} food without dropping under {@code floor}, and pays it. */
  static boolean payFood(PlayerRef player, double cost, int floor) {
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    return profile != null && profile.consumeFood(cost, floor);
  }

  /**
   * Food and saturation seen before Hungry Shield or Iron Stomach takes a hit into hunger, so a monitor handler can tell
   * how much of the hit went into food.
   */
  static final class Absorbs {
    private final Map<UUID, Double> before = new ConcurrentHashMap<>();

    /** Call from a handler that runs before the shield, at {@code HIGH}. */
    void before(PlayerRef player) {
      before.put(player.uuid(), (double) player.foodLevel() + player.saturation());
    }

    /** The food the shield took from this hit; call from a {@code MONITOR} handler. */
    double absorbed(PlayerRef player, EntityDamageEvent e) {
      Double seen = before.remove(player.uuid());
      if (seen == null) {
        return 0D;
      }
      return Math.max(0D, seen - (player.foodLevel() + player.saturation()));
    }

    void forget(UUID player) {
      before.remove(player);
    }
  }
}
