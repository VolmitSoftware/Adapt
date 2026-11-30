package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** How long each player has held an Insight look on one creature, through Insight's own line of sight. */
public final class GazeTimer {
  private final Map<UUID, Gaze> gazes = new ConcurrentHashMap<>();

  /**
   * Looks again for the player: the creature in their line of sight within {@code range} with the time they first
   * looked at it, or null when they look at none. Looking away or at another creature starts the timer over.
   */
  public @Nullable Gaze look(PlayerRef player, double range) {
    UUID playerId = player.uuid();
    LivingRef target = InsightLens.lookTarget(player, player.eyeLocation(), range);
    if (target == null || !target.isValid() || target.isDead()) {
      gazes.remove(playerId);
      return null;
    }
    Gaze previous = gazes.get(playerId);
    if (previous != null && previous.target().uuid().equals(target.uuid())) {
      return previous;
    }
    Gaze gaze = new Gaze(target, System.currentTimeMillis());
    gazes.put(playerId, gaze);
    return gaze;
  }

  public void forget(UUID playerId) {
    gazes.remove(playerId);
  }

  public void clear() {
    gazes.clear();
  }

  /** One held look: the creature and when the player first looked at it. */
  public record Gaze(LivingRef target, long since) {
    public long heldMillis(long now) {
      return Math.max(0L, now - since);
    }
  }
}
