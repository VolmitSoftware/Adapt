package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.api.client.ClientFeature;

/**
 * Channels and capability bits of the fidelity frames. They belong to protocol version 4 and share its capability
 * mask with {@code ClientProtocol}, which holds bits 0 to 21.
 */
public final class FidelityProtocol {
  public static final String NAMESPACE = "adapt";
  public static final String FX_PATH = "fx";
  public static final String FX_CHANNEL = NAMESPACE + ":" + FX_PATH;
  public static final String MOTION_PATH = "motion";
  public static final String MOTION_CHANNEL = NAMESPACE + ":" + MOTION_PATH;

  /** Emitter shapes arrive as {@link FxFrame.Shape} and are expanded on the client. */
  public static final int FX_SHAPES = 1 << 22;
  /** Named cues arrive as {@link FxFrame.Cue} and the attach frames. */
  public static final int FX_CUES = 1 << 23;
  /** The client draws {@link FxFrame.Mark} outlines, lines and ghosts. */
  public static final int MARKS = 1 << 24;
  /** The client runs movement kernels and reports {@link MotionFrame.MotionAct}. */
  public static final int MOTION = 1 << 25;
  /** The client renders holds and reports {@link MotionFrame.HoldAct}. */
  public static final int HOLDS = 1 << 26;
  /** The client draws layers, break waves, shockwaves, fly-ins and screen effects. */
  public static final int WORLD_UI = 1 << 27;
  /** Declared bindings are key mappings and report {@link MotionFrame.KeyAct}. */
  public static final int BINDINGS = 1 << 28;
  /** The client turns gravity frames and reports {@link MotionFrame.GravityAct}. */
  public static final int GRAVITY = 1 << 29;

  /** What a server without registered content serves to a player with the client mod. */
  public static final int BUKKIT_TIER = FX_SHAPES | FX_CUES | MARKS;
  /** What a mod server requires of every client. */
  public static final int MODDED_TIER = BUKKIT_TIER | MOTION | HOLDS | WORLD_UI | BINDINGS | GRAVITY;

  private FidelityProtocol() {
  }

  public static int bit(ClientFeature feature) {
    return switch (feature) {
      case FX_SHAPES -> FX_SHAPES;
      case FX_CUES -> FX_CUES;
      case MARKS -> MARKS;
      case MOTION -> MOTION;
      case HOLDS -> HOLDS;
      case WORLD_UI -> WORLD_UI;
      case BINDINGS -> BINDINGS;
      case GRAVITY -> GRAVITY;
    };
  }
}
