package art.arcane.adapt.api.client;

import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.internal.CueHooks;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.FrameRegistry;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * The client side of the API, for mods that draw their own skill art in code. Optional: an addon without client
 * code gets a themed page, hover frame and toast from the theme kit JSON in its asset bundle, or a generated theme
 * when it ships none.
 *
 * <p>Call it from client initialisation only. The classes here load on a dedicated server, where they do nothing.
 */
@ApiStatus.Experimental
public final class AdaptClientApi {
  private AdaptClientApi() {
  }

  /**
   * Whether {@code viewer}'s client mod negotiated {@code feature} with this server. Server-side, and false for a
   * player without the mod. Content rarely needs it: a cue carries its own fallback.
   */
  public static boolean renders(PlayerRef viewer, ClientFeature feature) {
    return Engine.port(ClientFeatures.class, ClientFeatures.NONE).renders(viewer, feature);
  }

  /**
   * Adds a hook that may drop or swap each cue the server sends before this client draws it, so a client mod can draw
   * its own in its place. Client-side.
   */
  public static CueHook.Registration onCue(CueHook hook) {
    return CueHooks.register(hook);
  }

  /** Where skills register hover frames drawn in code. */
  public static ThemeRegistry themes() {
    return FrameRegistry.INSTANCE;
  }
}
