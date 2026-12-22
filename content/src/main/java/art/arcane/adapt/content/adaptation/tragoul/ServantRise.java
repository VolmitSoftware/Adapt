package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * How servants look where render layers exist: each wears the servant layer (owner sigil, bound-bone tint in the
 * owner's colour, role badge), and a raised servant claws up out of the ground. The server eases it up from below its
 * feet over {@link #RISE_TICKS} with its AI held until it stands.
 */
public final class ServantRise {
  public static final int RISE_TICKS = 20;
  public static final int BADGE_BLADE = 3;
  public static final int BADGE_TOWER = 4;
  static final double DEPTH = 1.9D;

  private ServantRise() {
  }

  public static boolean available() {
    return LayerPort.current().available();
  }

  /** How far below its standing spot the servant is {@code tick} ticks into the rise; 0 once it stands. */
  static double depthAt(int tick, int riseTicks, double depth) {
    if (riseTicks <= 0 || tick >= riseTicks) {
      return 0D;
    }
    if (tick <= 0) {
      return depth;
    }
    double left = 1D - ((double) tick / riseTicks);
    return depth * left * left * left;
  }

  /** The bound-bone tint of an owner's servants, the same for every servant of that owner. */
  public static Rgb ownerTint(UUID owner) {
    int hash = owner.hashCode();
    int red = 150 + ((hash >>> 16) & 0x5F);
    int green = 120 + ((hash >>> 8) & 0x5F);
    int blue = 110 + (hash & 0x5F);
    return new Rgb(red, green, blue);
  }

  /** Shows or refreshes the servant layer with the badge of {@code badge}; false where layers are not drawn. */
  public static boolean mark(MobRef servant, UUID owner, int badge) {
    return TragoulCues.layer(servant, LayerSpec.of(TragOulDeclarations.LAYER_SERVANT).value(badge)
        .tint(ownerTint(owner)));
  }

  /**
   * Starts the rise of a servant standing at {@code stand}; false where layers are not drawn, and the caller keeps its
   * summon ritual. {@code reverse} plays the bones gathering back together on the spot instead of climbing.
   */
  public static boolean rise(ContentComponent owner, MobRef servant, Loc stand, @Nullable PlayerRef cause,
                             boolean reverse) {
    if (!available()) {
      return false;
    }
    TragoulCues.play(owner, stand, reverse ? TragOulDeclarations.CUE_REASSEMBLE : TragOulDeclarations.CUE_RISE,
        FxArgs.builder().entity("servant", servant.uuid()).integer("ticks", RISE_TICKS).build(), FxPriority.GAMEPLAY,
        cause, (FxEmitter ignored) -> {
        });
    if (reverse) {
      return true;
    }
    boolean aware = servant.isAware();
    servant.setAware(false);
    servant.setGravity(false);
    servant.teleport(stand.add(0D, -DEPTH, 0D), TeleportCause.PLUGIN);
    step(servant, stand, 1, aware);
    return true;
  }

  /**
   * Sinks the servant into the ground below where it stands over {@code ticks} with its AI held, then runs
   * {@code done} on its thread. False, and {@code done} never run, when the servant is gone or dies on the way. Call on
   * the servant's thread.
   */
  public static boolean sink(ContentComponent owner, MobRef servant, int ticks, Runnable done) {
    if (!servant.isValid() || servant.isDead()) {
      return false;
    }
    Loc stand = servant.location();
    servant.setAware(false);
    servant.setGravity(false);
    sinkStep(servant, stand, 1, Math.max(1, ticks), done);
    return true;
  }

  /** How far below its standing spot a sinking servant is {@code tick} ticks in; {@code depth} once it is under. */
  static double sunkAt(int tick, int sinkTicks, double depth) {
    if (sinkTicks <= 0 || tick >= sinkTicks) {
      return depth;
    }
    if (tick <= 0) {
      return 0D;
    }
    double done = (double) tick / sinkTicks;
    return depth * done * done;
  }

  private static void sinkStep(MobRef servant, Loc stand, int tick, int ticks, Runnable done) {
    AdaptApi.scheduler().runEntity(servant, () -> {
      if (!servant.isValid() || servant.isDead()) {
        return;
      }
      servant.teleport(stand.add(0D, -sunkAt(tick, ticks, DEPTH), 0D), TeleportCause.PLUGIN);
      if (tick >= ticks) {
        done.run();
        return;
      }
      sinkStep(servant, stand, tick + 1, ticks, done);
    }, 1L);
  }

  private static void step(MobRef servant, Loc stand, int tick, boolean aware) {
    AdaptApi.scheduler().runEntity(servant, () -> {
      if (!servant.isValid() || servant.isDead()) {
        return;
      }
      double depth = depthAt(tick, RISE_TICKS, DEPTH);
      servant.teleport(stand.add(0D, -depth, 0D), TeleportCause.PLUGIN);
      if (depth <= 0D) {
        servant.setGravity(true);
        servant.setAware(aware);
        return;
      }
      step(servant, stand, tick + 1, aware);
    }, 1L);
  }
}
