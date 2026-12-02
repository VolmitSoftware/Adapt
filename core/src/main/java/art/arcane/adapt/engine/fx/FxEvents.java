package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.event.AdaptEffectEvent;

/** Posts {@link AdaptEffectEvent} on the core bus. Check {@link #listening()} first so nothing is built without one. */
public final class FxEvents {
  private FxEvents() {
  }

  /** Whether a handler would receive an {@link AdaptEffectEvent}. */
  public static boolean listening() {
    AdaptCore core = AdaptCore.current();
    return core != null && core.getBus().hasListeners(AdaptEffectEvent.class);
  }

  /** {@code event} after every handler saw it; unchanged when Adapt is not running. */
  public static AdaptEffectEvent post(AdaptEffectEvent event) {
    AdaptCore core = AdaptCore.current();
    return core == null ? event : core.getBus().post(event);
  }
}
