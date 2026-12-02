package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.TaskHandle;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The streak a steered arrow is drawn as: on a modded server every client draws the arrow as a red line while it
 * carries {@link RangedFidelity#CUE_SEEK_TRAIL}. Steering code calls {@link #hold} on each tick it turns the arrow; the
 * cue ends once steering has not held it for {@link #IDLE_TICKS} ticks, which also covers an arrow that lands or dies.
 */
public final class SeekTrail {
  static final int IDLE_TICKS = 4;
  private static final long IDLE_MILLIS = IDLE_TICKS * 50L;
  private static final long SWEEP_TICKS = 2L;
  private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();
  private static volatile @Nullable TaskHandle sweeper;

  private SeekTrail() {
  }

  /**
   * Keeps the streak on {@code arrow}, started for {@code owner} on the first call. True while clients draw it, so the
   * caller skips its particle trail.
   */
  public static boolean hold(ContentComponent owner, ProjectileRef arrow) {
    UUID arrowId = arrow.uuid();
    long now = System.currentTimeMillis();
    Held held = HELD.get(arrowId);
    if (held != null) {
      held.steered = now;
      return held.attach.active();
    }
    PlayerRef shooter = arrow.shooter() instanceof PlayerRef player ? player : null;
    Held fresh = new Held(Fx.attach(owner, arrow, FxCue.of(RangedFidelity.CUE_SEEK_TRAIL), FxKind.AESTHETIC, shooter), now);
    HELD.put(arrowId, fresh);
    sweep();
    return fresh.attach.active();
  }

  private static synchronized void sweep() {
    TaskHandle running = sweeper;
    if (running != null && !running.isCancelled()) {
      return;
    }
    sweeper = AdaptApi.scheduler().repeatGlobal(() -> {
      long stale = System.currentTimeMillis() - IDLE_MILLIS;
      for (Map.Entry<UUID, Held> entry : HELD.entrySet()) {
        Held held = entry.getValue();
        if ((!held.attach.active() || held.steered < stale) && HELD.remove(entry.getKey(), held)) {
          held.attach.end();
        }
      }
    }, SWEEP_TICKS, SWEEP_TICKS);
  }

  private static final class Held {
    private final FxAttach attach;
    private volatile long steered;

    private Held(FxAttach attach, long steered) {
      this.attach = attach;
      this.steered = steered;
    }
  }
}
