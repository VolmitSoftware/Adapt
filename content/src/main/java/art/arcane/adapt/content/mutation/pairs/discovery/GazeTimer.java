package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** How long each player has held an Insight look on one creature, through Insight's own line of sight. */
public final class GazeTimer {
  private final Map<UUID, Gaze> gazes = new ConcurrentHashMap<>();

  /**
   * Looks again for the player: the creature in their line of sight within {@code range} with the time they first
   * looked at it, or null when they look at none. Looking away or at another creature starts the timer over.
   */
  public @Nullable Gaze look(PlayerRef player, double range) {
    return hold(player, InsightLens.lookTarget(player, player.eyeLocation(), range));
  }

  /**
   * As {@link #look}, but a creature passing {@code seeThrough} counts as looked at without line of sight. A player
   * never does.
   */
  public @Nullable Gaze lookThrough(PlayerRef player, double range, Predicate<LivingRef> seeThrough) {
    LivingRef target = InsightLens.lookTarget(player, player.eyeLocation(), range);
    if (target == null && Double.isFinite(range) && range > 0D) {
      Loc eye = player.eyeLocation();
      UUID playerId = player.uuid();
      RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), range, 0.3D,
          (EntityRef entity) -> entity instanceof LivingRef living && !(entity instanceof PlayerRef)
              && !entity.uuid().equals(playerId) && seeThrough.test(living));
      target = hit != null && hit.entity() instanceof LivingRef living ? living : null;
    }
    return hold(player, target);
  }

  private @Nullable Gaze hold(PlayerRef player, @Nullable LivingRef target) {
    UUID playerId = player.uuid();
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
