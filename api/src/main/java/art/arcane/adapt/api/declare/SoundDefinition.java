package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A sound event the client mod ships in {@code sounds.json}. {@code fallback} is the vanilla sound a client without
 * it hears.
 */
@ApiStatus.Experimental
public record SoundDefinition(Id id, Id fallback) {
  public SoundDefinition {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(fallback, "fallback");
  }
}
