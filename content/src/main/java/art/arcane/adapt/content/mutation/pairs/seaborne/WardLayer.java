package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extra Tidal Ward room an ability adds: its own absorption ceiling and points on top of the ward's, which Tidal
 * Ward's own refresh never clamps. Points grow while the ability's condition holds and drain when it does not.
 */
final class WardLayer {
  private final String owner;
  private final String slot;
  private final Map<UUID, Double> points = new ConcurrentHashMap<>();

  WardLayer(String owner, String slot) {
    this.owner = owner;
    this.slot = slot;
  }

  /** Moves the player's extra points by {@code delta}, kept within 0 and {@code cap}; the change made. */
  double shift(PlayerRef player, double delta, double cap) {
    if (!player.hasAttribute(Attributes.MAX_ABSORPTION) && !AdaptAttributeService.get().isEmulated(Attributes.MAX_ABSORPTION)) {
      return 0D;
    }
    double before = Math.min(points.getOrDefault(player.uuid(), 0D), Math.max(0D, player.absorption()));
    double next = Math.max(0D, Math.min(cap, before + delta));
    if (next == before) {
      return 0D;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (next > 0D) {
      points.put(player.uuid(), next);
      attributes.apply(player, owner, slot, Attributes.MAX_ABSORPTION, next, AttributeOperation.ADD_VALUE);
    } else {
      points.remove(player.uuid());
      attributes.remove(player, owner, slot, Attributes.MAX_ABSORPTION);
    }
    player.setAbsorption(Math.max(0D, player.absorption() + (next - before)));
    return next - before;
  }

  /** The player's extra points. */
  double held(PlayerRef player) {
    return points.getOrDefault(player.uuid(), 0D);
  }

  /** Takes the player's extra points away. */
  void drop(PlayerRef player) {
    shift(player, -held(player), 0D);
  }

  void forget(UUID player) {
    points.remove(player);
  }
}
