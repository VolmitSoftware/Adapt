package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A vehicle (boat, minecart, ridden mob) moved this tick. Read-only. */
@ApiStatus.AvailableSince("1.0.0")
public final class VehicleMoveEvent extends AdaptEvent {
  private final EntityRef vehicle;
  private final Loc from;
  private final Loc to;

  public VehicleMoveEvent(EntityRef vehicle, Loc from, Loc to) {
    this.vehicle = Objects.requireNonNull(vehicle, "vehicle");
    this.from = Objects.requireNonNull(from, "from");
    this.to = Objects.requireNonNull(to, "to");
  }

  /** The vehicle. */
  public EntityRef vehicle() {
    return vehicle;
  }

  /** Position at the start of the tick. */
  public Loc from() {
    return from;
  }

  /** Position at the end of the tick. */
  public Loc to() {
    return to;
  }

  /** The vehicle, same as {@link #vehicle()}. */
  public EntityRef entity() {
    return vehicle;
  }
}
