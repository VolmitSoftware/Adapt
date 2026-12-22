package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The streak a steered arrow is drawn as: every client that draws cues, on any server, draws the arrow as a line while
 * it carries {@link RangedFidelity#CUE_SEEK_TRAIL}. Steering code calls {@link #hold} on each tick it turns the arrow;
 * the cue ends once steering has not held it for {@link #IDLE_TICKS} ticks, which also covers an arrow that lands or
 * dies.
 */
public final class SeekTrail {
  static final int IDLE_TICKS = 4;
  private static final long IDLE_MILLIS = IDLE_TICKS * 50L;
  private static final long SWEEP_TICKS = 2L;
  private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();
  private static volatile @Nullable TaskHandle sweeper;

  private SeekTrail() {
  }

  /** The streak's colours: {@code tail} far behind the arrow, {@code head} at it. */
  public record Colors(Rgb tail, Rgb head) {
    /** Heartseeker's: fletching green at the tail blending into a hot red head. */
    public static final Colors HEARTSEEKER = new Colors(SkillMaterial.RANGED_LIGHT, Rgb.of(0xFF6A4A));
  }

  /** As {@link #hold(ContentComponent, ProjectileRef, Colors)} in the default red streak. */
  public static boolean hold(ContentComponent owner, ProjectileRef arrow) {
    return hold(owner, arrow, null);
  }

  /**
   * Keeps the streak on {@code arrow}, started for {@code owner} in {@code colors} on the first call. True while some
   * client draws it; plain viewers still need their particle trail.
   */
  public static boolean hold(ContentComponent owner, ProjectileRef arrow, @Nullable Colors colors) {
    UUID arrowId = arrow.uuid();
    long now = System.currentTimeMillis();
    Held held = HELD.get(arrowId);
    if (held != null) {
      held.steered = now;
      return held.attach.active();
    }
    PlayerRef shooter = arrow.shooter() instanceof PlayerRef player ? player : null;
    FxCue cue = colors == null ? FxCue.of(RangedFidelity.CUE_SEEK_TRAIL) : new FxCue(RangedFidelity.CUE_SEEK_TRAIL,
        FxArgs.builder().color("tail", colors.tail()).color("head", colors.head()).build());
    Held fresh = new Held(Fx.attachForClients(owner, arrow, cue, FxKind.AESTHETIC, shooter), now);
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
