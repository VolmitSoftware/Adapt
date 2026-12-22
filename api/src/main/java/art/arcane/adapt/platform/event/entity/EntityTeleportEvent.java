package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A creature other than a player teleports itself: an enderman, a shulker, a mob eating chorus fruit. Cancelling keeps
 * it in place. Mutable: to, cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class EntityTeleportEvent extends CancellableEvent {
  private final EntityRef entity;
  private final Loc from;
  private Loc to;

  public EntityTeleportEvent(EntityRef entity, Loc from, Loc to) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.from = Objects.requireNonNull(from, "from");
    this.to = Objects.requireNonNull(to, "to");
  }

  /** The teleporting entity. */
  public EntityRef entity() {
    return entity;
  }

  /** Where it stands now. */
  public Loc from() {
    return from;
  }

  /** Where it lands. */
  public Loc to() {
    return to;
  }

  /** Moves the landing point; it must be in the same world. */
  public void setTo(Loc to) {
    this.to = Objects.requireNonNull(to, "to");
  }
}
