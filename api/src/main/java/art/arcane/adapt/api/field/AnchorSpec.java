package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A cue held at a position under {@code channel} and {@code key}; placing the same pair again replaces it.
 * {@code lifetimeTicks} 0 means until removed. A persistent anchor is saved with its chunk.
 */
@ApiStatus.Experimental
public record AnchorSpec(Id channel, String key, FxCue cue, int lifetimeTicks, boolean persistent) {
  public AnchorSpec {
    Objects.requireNonNull(channel, "channel");
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(cue, "cue");
  }
}
