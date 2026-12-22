package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A creeper, TNT or another explosive is about to explode. Cancelling stops the explosion; a creeper's fuse starts
 * over. Mutable: radius, cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class ExplosionPrimeEvent extends CancellableEvent {
  private final EntityRef entity;
  private float radius;
  private final boolean fire;

  public ExplosionPrimeEvent(EntityRef entity, float radius, boolean fire) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.radius = radius;
    this.fire = fire;
  }

  /** The exploding entity. */
  public EntityRef entity() {
    return entity;
  }

  /** Explosion power. */
  public float radius() {
    return radius;
  }

  /** Whether the explosion sets fires. */
  public boolean fire() {
    return fire;
  }

  /** Changes the explosion power; negative values become 0. */
  public void setRadius(float radius) {
    this.radius = Math.max(0F, radius);
  }
}
