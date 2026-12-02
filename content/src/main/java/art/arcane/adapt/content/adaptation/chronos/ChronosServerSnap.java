package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A predicted snap the server starts: the client covers the way to the target in one tick with no collision, and
 * {@code arrived} runs once the move is reported. Where motion is not predicted {@link #snap} returns false and the
 * caller teleports as before.
 */
public final class ChronosServerSnap {
  private static final MotionTuning TUNING = new MotionTuning(1, Map.of());

  private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
  private final Id kernel;
  private final KernelGrants grants;

  public ChronosServerSnap(MotionListener arrived) {
    this(ChronosSnapKernel.SERVER_SNAP, arrived);
  }

  /** A snap on {@code kernel}, a declared {@link ChronosSnapKernel} whose cue suits the ability that starts it. */
  public ChronosServerSnap(Id kernel, MotionListener arrived) {
    this.kernel = kernel;
    this.grants = new KernelGrants(kernel, (PlayerRef player, MotionResult result) -> {
      if (pending.remove(player.uuid())) {
        arrived.acted(player, result);
      }
    });
  }

  /** Starts the snap to {@code target}; false where it cannot be predicted, so nothing moved. */
  public boolean snap(PlayerRef player, Loc target) {
    if (!KernelGrants.available() || !target.sameWorld(player.location())) {
      return false;
    }
    grants.sync(player, TUNING);
    pending.add(player.uuid());
    if (MotionLedger.port().enter(player, kernel, ChronosSnapKernel.SNAPPING,
        target.position())) {
      return true;
    }
    pending.remove(player.uuid());
    return false;
  }

  public void forget(UUID player) {
    pending.remove(player);
    grants.forget(player);
  }
}
