package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A named effect and its parameters, as one unit a capable client renders by itself. */
@ApiStatus.Experimental
public record FxCue(Id id, FxArgs args) {
  public FxCue {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(args, "args");
  }

  public static FxCue of(Id id) {
    return new FxCue(id, FxArgs.EMPTY);
  }
}
