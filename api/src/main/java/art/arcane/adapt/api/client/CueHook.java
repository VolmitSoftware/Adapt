package art.arcane.adapt.api.client;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Decides how a cue the server sent is drawn on this client; registered through {@link AdaptClientApi#onCue}. Runs on
 * the client thread before the cue starts. Hooks run in registration order, each seeing what the one before returned.
 */
@ApiStatus.Experimental
@FunctionalInterface
public interface CueHook {
  /**
   * @param cue      the cue as received
   * @param skill    the skill whose palette colours it, or null
   * @param entityId the entity it is anchored on or follows, or -1
   * @return the cue to draw: {@code cue} to leave it, another to draw that instead, null to draw nothing
   */
  @Nullable FxCue received(FxCue cue, @Nullable Id skill, int entityId);

  /** A hook registered through {@link AdaptClientApi#onCue}; keep it to remove the hook again. */
  @ApiStatus.NonExtendable
  interface Registration {
    /** Removes the hook. Safe to call twice. */
    void remove();
  }
}
