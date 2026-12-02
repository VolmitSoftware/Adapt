package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * One look and behaviour of an {@link EntityKind}. {@code fallbackEntity} is the vanilla entity a platform without
 * registered content spawns in its place.
 */
@ApiStatus.Experimental
public record EntityStyle(Id id, EntityKind kind, Id fallbackEntity) {
  public EntityStyle {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(fallbackEntity, "fallbackEntity");
  }
}
