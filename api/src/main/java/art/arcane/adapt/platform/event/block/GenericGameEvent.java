package art.arcane.adapt.platform.event.block;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A game event (a step, a block place, an item drop) is about to send its vibration. Cancelling silences it for sculk
 * sensors, shriekers and wardens.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class GenericGameEvent extends CancellableEvent {
  private final Id gameEvent;
  private final Loc at;
  private final EntityRef entity;
  private final int radius;

  public GenericGameEvent(Id gameEvent, Loc at, @Nullable EntityRef entity, int radius) {
    this.gameEvent = Objects.requireNonNull(gameEvent, "gameEvent");
    this.at = Objects.requireNonNull(at, "at");
    this.entity = entity;
    this.radius = radius;
  }

  /** The game event, such as minecraft:step. */
  public Id gameEvent() {
    return gameEvent;
  }

  /** Where it happens. */
  public Loc at() {
    return at;
  }

  /** The entity causing it, or null. */
  public @Nullable EntityRef entity() {
    return entity;
  }

  /** How far it is heard, in blocks. */
  public int radius() {
    return radius;
  }
}
