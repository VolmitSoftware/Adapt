package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A zombie or vindicator is about to break a door down. Cancelling keeps the door. */
@ApiStatus.AvailableSince("1.0.0")
public final class EntityBreakDoorEvent extends CancellableEvent {
  private final LivingRef entity;
  private final BlockRef door;

  public EntityBreakDoorEvent(LivingRef entity, BlockRef door) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.door = Objects.requireNonNull(door, "door");
  }

  /** The mob breaking the door. */
  public LivingRef entity() {
    return entity;
  }

  /** The door block. */
  public BlockRef door() {
    return door;
  }
}
