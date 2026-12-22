package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * An entity is about to break a painting, item frame or leash knot, by a hit, a projectile or an explosion it caused.
 * Cancelling keeps it.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class HangingBreakByEntityEvent extends CancellableEvent {
  private final EntityRef entity;
  private final EntityRef remover;

  public HangingBreakByEntityEvent(EntityRef entity, @Nullable EntityRef remover) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.remover = remover;
  }

  /** The hanging entity. */
  public EntityRef entity() {
    return entity;
  }

  /** The entity responsible, or null. */
  public @Nullable EntityRef remover() {
    return remover;
  }
}
