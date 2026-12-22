package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * An entity sets another on fire: Fire Aspect, a flaming arrow, a burning zombie hit, a fire charge. Cancelling keeps
 * the target from burning. Mutable: ticks, cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class EntityCombustByEntityEvent extends CancellableEvent {
  private final EntityRef entity;
  private final EntityRef combuster;
  private int ticks;

  public EntityCombustByEntityEvent(EntityRef entity, EntityRef combuster, int ticks) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.combuster = Objects.requireNonNull(combuster, "combuster");
    this.ticks = ticks;
  }

  /** The entity catching fire. */
  public EntityRef entity() {
    return entity;
  }

  /** The entity that sets it on fire: the attacker or the burning projectile. */
  public EntityRef combuster() {
    return combuster;
  }

  /** Burn time in ticks. */
  public int ticks() {
    return ticks;
  }

  /** Changes the burn time; negative values become 0. */
  public void setTicks(int ticks) {
    this.ticks = Math.max(0, ticks);
  }
}
