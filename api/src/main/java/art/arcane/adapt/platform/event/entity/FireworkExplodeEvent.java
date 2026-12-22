package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A firework rocket is about to burst. Cancelling removes it without a burst or damage. */
@ApiStatus.AvailableSince("1.0.0")
public final class FireworkExplodeEvent extends CancellableEvent {
  private final EntityRef entity;
  private final EntityRef shooter;

  public FireworkExplodeEvent(EntityRef entity, @Nullable EntityRef shooter) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.shooter = shooter;
  }

  /** The firework rocket. */
  public EntityRef entity() {
    return entity;
  }

  /** Who launched it, or null. */
  public @Nullable EntityRef shooter() {
    return shooter;
  }
}
