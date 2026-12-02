package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;

/**
 * The server's effects mode ({@code effects.mode}). Outside FULL an aesthetic effect plays no cue, mesh or display
 * rig: its emitters draw small coloured dust, and a cue or rig is replaced by a short {@link #standIn}. Under
 * PER_PLAYER both reach the causing player alone. Functional effects ignore the mode.
 */
public final class FxModes {
  private static final double STAND_IN_RADIUS = 0.8D;
  private static final double MIN_RADIUS = 0.4D;
  private static final double MAX_RADIUS = 2.5D;
  private static final ThreadLocal<Boolean> QUIET = new ThreadLocal<>();

  private FxModes() {
  }

  public static AdaptConfig.Effects.Mode mode() {
    AdaptConfig config = AdaptConfig.get();
    AdaptConfig.Effects effects = config == null ? null : config.getEffects();
    return effects == null ? AdaptConfig.Effects.Mode.FULL : effects.getMode();
  }

  /** Whether an effect of {@code kind} is drawn as simple particles instead of cues, meshes and rigs. */
  public static boolean degraded(FxKind kind) {
    return kind != FxKind.FUNCTIONAL && mode() != AdaptConfig.Effects.Mode.FULL;
  }

  /** Whether an effect of {@code kind} caused by {@code cause} has nobody to show to: PER_PLAYER with no cause. */
  static boolean ownerless(FxKind kind, PlayerRef cause) {
    return kind != FxKind.FUNCTIONAL && cause == null && mode() == AdaptConfig.Effects.Mode.PER_PLAYER;
  }

  /** The player a degraded effect is limited to, or null when everyone nearby sees it. */
  static PlayerRef audience(FxKind kind, PlayerRef cause) {
    return kind != FxKind.FUNCTIONAL && mode() == AdaptConfig.Effects.Mode.PER_PLAYER ? cause : null;
  }

  /** {@code emitter} as the mode draws an effect of {@code kind}: simplified, and only to the cause under PER_PLAYER. */
  static FxEmitter apply(FxEmitter emitter, FxKind kind, PlayerRef cause) {
    if (!degraded(kind) || !(emitter instanceof WorldEmitter world) || emitter == WorldEmitter.NO_OP) {
      return emitter;
    }
    world.simplify();
    PlayerRef only = audience(kind, cause);
    return only == null ? world : world.only(only);
  }

  /** Runs {@code task} with aesthetic particles off, so a degraded cue's fallback keeps only its sounds. */
  public static void quietly(Runnable task) {
    Boolean outer = QUIET.get();
    QUIET.set(Boolean.TRUE);
    try {
      task.run();
    } finally {
      if (outer == null) {
        QUIET.remove();
      } else {
        QUIET.set(outer);
      }
    }
  }

  static boolean quiet() {
    return QUIET.get() != null;
  }

  /** The short shape a degraded cue or rig draws in its place: a small ring and a puff at its anchor. */
  public static void standIn(FxEmitter emitter, double radius) {
    if (emitter == null || emitter == WorldEmitter.NO_OP) {
      return;
    }
    double clamped = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
    emitter.dustRing(clamped, 12, 0.8F)
        .dustRing(clamped * 0.6D, 8, 0.8F)
        .dustBurst(6, 0.2D, 0.8F);
  }

  /** The stand-in radius a cue's arguments suggest. */
  public static double radius(FxArgs args) {
    if (args == null) {
      return STAND_IN_RADIUS;
    }
    return args.number("radius", STAND_IN_RADIUS);
  }

  public static double defaultRadius() {
    return STAND_IN_RADIUS;
  }
}
