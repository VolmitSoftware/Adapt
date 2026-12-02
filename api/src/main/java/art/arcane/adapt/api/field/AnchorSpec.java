package art.arcane.adapt.api.field;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A cue held at a position under {@code channel} and {@code key}; placing the same pair again replaces it.
 * {@code lifetimeTicks} 0 means until removed. A persistent anchor is saved with its chunk, {@code item} included.
 */
@ApiStatus.Experimental
public record AnchorSpec(Id channel, String key, FxCue cue, int lifetimeTicks, boolean persistent,
                         @Nullable ItemRef item) {
  public AnchorSpec {
    Objects.requireNonNull(channel, "channel");
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(cue, "cue");
  }

  public AnchorSpec(Id channel, String key, FxCue cue, int lifetimeTicks, boolean persistent) {
    this(channel, key, cue, lifetimeTicks, persistent, null);
  }

  /** Carries an item with the anchor; a persistent anchor saves it with its chunk and gives it back after a restart. */
  public AnchorSpec withItem(ItemRef carried) {
    return new AnchorSpec(channel, key, cue, lifetimeTicks, persistent, carried);
  }
}
