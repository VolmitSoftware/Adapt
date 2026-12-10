package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Screen effects on one player's client. Each play reports false for a viewer whose client does not draw them, and
 * the caller then uses its potion or particle stand-in as before.
 */
@ApiStatus.Experimental
public interface ScreenPort {
  ScreenPort NONE = new ScreenPort() {
  };

  static ScreenPort current() {
    return Presentation.port(ScreenPort.class, Engine.port(ScreenPort.class, NONE));
  }

  default boolean renders(PlayerRef viewer) {
    return false;
  }

  default boolean play(PlayerRef viewer, ScreenFx effect) {
    return false;
  }

  default void stop(PlayerRef viewer, Id effect) {
  }

  /**
   * Shows or updates a HUD widget from {@link HudWidgets} on the viewer's screen; the args names are listed there.
   * Showing the same widget again replaces its args. False for a viewer whose client does not draw it.
   */
  default boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
    return false;
  }

  default void clearHud(PlayerRef viewer, Id widget) {
  }

  /**
   * A small result bar over {@code block} on the viewer's screen, filled to {@code fill} from 0 to 1, for
   * {@code ticks}; a fill up to 2 reaches past full in a second colour. The same block again replaces it.
   */
  default boolean resultBar(PlayerRef viewer, BlockRef block, float fill, int ticks) {
    return false;
  }
}
