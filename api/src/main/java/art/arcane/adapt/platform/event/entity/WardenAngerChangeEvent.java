package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A warden's anger at a suspect is about to change. Cancelling keeps the old anger. Mutable: newAnger, cancelled. */
@ApiStatus.AvailableSince("1.0.0")
public final class WardenAngerChangeEvent extends CancellableEvent {
  private final MobRef warden;
  private final EntityRef target;
  private final int oldAnger;
  private int newAnger;

  public WardenAngerChangeEvent(MobRef warden, @Nullable EntityRef target, int oldAnger, int newAnger) {
    this.warden = Objects.requireNonNull(warden, "warden");
    this.target = target;
    this.oldAnger = oldAnger;
    this.newAnger = newAnger;
  }

  /** The warden. */
  public MobRef warden() {
    return warden;
  }

  /** The suspect, or null when the platform does not say. */
  public @Nullable EntityRef target() {
    return target;
  }

  /** Anger before the change, 0 to 150. */
  public int oldAnger() {
    return oldAnger;
  }

  /** Anger after the change, 0 to 150. */
  public int newAnger() {
    return newAnger;
  }

  /** The warden, same as {@link #warden()}. */
  public MobRef entity() {
    return warden;
  }

  /** Sets the anger the change ends at, clamped to 0 to 150. */
  public void setNewAnger(int anger) {
    this.newAnger = Math.max(0, Math.min(150, anger));
  }
}
