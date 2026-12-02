package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A thin beam of light that slowly circles a player at the edge of one of their auras, seen only by that player's own
 * client. An aura holds it on each refresh; once the holds stop it fades out and ends.
 */
public final class AuraBeam {
  public static final Id CUE = Id.adapt("look/aura_beam");
  private static final long SWEEP_TICKS = 10L;
  private static final long FADE_TICKS = 12L;
  private static final Map<Key, Held> HELD = new ConcurrentHashMap<>();
  private static volatile @Nullable TaskHandle sweeper;

  private final ContentComponent owner;
  private final Rgb color;
  private final long holdMillis;

  /** A beam for {@code owner}'s aura in {@code color} that lasts {@code holdMillis} past each {@link #hold}. */
  public AuraBeam(ContentComponent owner, Rgb color, long holdMillis) {
    this.owner = owner;
    this.color = color;
    this.holdMillis = Math.max(500L, holdMillis);
  }

  private record Key(ContentComponent owner, UUID player) {
  }

  private static final class Held {
    private final FxAttach attach;
    private final Rgb color;
    private final double phase;
    private volatile double radius;
    private volatile long until;

    private Held(FxAttach attach, Rgb color, double phase, double radius, long until) {
      this.attach = attach;
      this.color = color;
      this.phase = phase;
      this.radius = radius;
      this.until = until;
    }
  }

  /** Starts or keeps the beam round {@code player} at {@code radius}. */
  public void hold(PlayerRef player, double radius) {
    if (player == null || !player.isOnline() || radius <= 0D) {
      return;
    }
    Key key = new Key(owner, player.uuid());
    long until = System.currentTimeMillis() + holdMillis;
    Held held = HELD.get(key);
    if (held != null && held.attach.active()) {
      held.until = until;
      if (Math.abs(held.radius - radius) > 0.05D) {
        held.radius = radius;
        held.attach.update(args(radius, held.phase, color, false));
      }
      return;
    }
    double phase = (player.uuid().getLeastSignificantBits() & 0xFFL) / 255D * Math.PI * 2D
        + (owner.getId().hashCode() & 0xFF) / 255D * Math.PI;
    FxAttach attach = Fx.attach(owner, player, new FxCue(CUE, args(radius, phase, color, false)), FxKind.AESTHETIC, player);
    if (!attach.active()) {
      return;
    }
    HELD.put(key, new Held(attach, color, phase, radius, until));
    sweep();
  }

  /** Fades {@code player}'s beam out now. */
  public void release(UUID player) {
    Held held = HELD.remove(new Key(owner, player));
    if (held != null) {
      fadeOut(held);
    }
  }

  private static FxArgs args(double radius, double phase, Rgb color, boolean out) {
    return FxArgs.builder().number("radius", radius).number("phase", phase).color("color", color).flag("out", out).build();
  }

  private static void fadeOut(Held held) {
    if (!held.attach.active()) {
      return;
    }
    held.attach.update(args(held.radius, held.phase, held.color, true));
    if (!AdaptApi.scheduler().runGlobal(held.attach::end, FADE_TICKS)) {
      held.attach.end();
    }
  }

  private static synchronized void sweep() {
    TaskHandle running = sweeper;
    if (running != null && !running.isCancelled()) {
      return;
    }
    sweeper = AdaptApi.scheduler().repeatGlobal(() -> {
      long now = System.currentTimeMillis();
      for (Map.Entry<Key, Held> entry : HELD.entrySet()) {
        Held held = entry.getValue();
        if (!held.attach.active()) {
          HELD.remove(entry.getKey(), held);
        } else if (held.until < now && HELD.remove(entry.getKey(), held)) {
          fadeOut(held);
        }
      }
    }, SWEEP_TICKS, SWEEP_TICKS);
  }
}
