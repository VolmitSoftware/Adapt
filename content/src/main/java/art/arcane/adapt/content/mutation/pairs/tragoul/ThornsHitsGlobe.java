package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The mobs that share one of a player's hits through Globe of Pain. Globe of Pain deals each share as a new hit from
 * the player while the first hit is still being handled, so a hit that opens inside another is a share of it. The
 * owner calls {@link #open} from a {@code LOWEST} handler and {@link #close} from a {@code MONITOR} one that also sees
 * cancelled hits.
 */
final class ThornsHitsGlobe {
  private static final long STALE_MILLIS = 1_000L;
  private static final int MAX_SHARES = 16;
  private final Map<UUID, Hit> open;

  ThornsHitsGlobe(Map<UUID, Hit> open) {
    this.open = open;
  }

  /** Records a hit by a player; true when it is a share of a hit still open. */
  boolean open(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return false;
    }
    long now = System.currentTimeMillis();
    Hit hit = open.get(player.uuid());
    if (hit == null || now - hit.openedAt > STALE_MILLIS) {
      open.put(player.uuid(), new Hit(now));
      return false;
    }
    hit.depth++;
    if (hit.shares.size() < MAX_SHARES) {
      hit.shares.add(target);
    }
    return true;
  }

  /** Ends a hit; the mobs that shared it once the first hit itself closes, else null. */
  @Nullable List<LivingRef> close(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return null;
    }
    Hit hit = open.get(player.uuid());
    if (hit == null) {
      return null;
    }
    if (hit.depth > 0) {
      hit.depth--;
      return null;
    }
    open.remove(player.uuid(), hit);
    return hit.shares;
  }

  static final class Hit {
    private final long openedAt;
    private final List<LivingRef> shares = new ArrayList<>();
    private int depth;

    private Hit(long openedAt) {
      this.openedAt = openedAt;
    }
  }
}
