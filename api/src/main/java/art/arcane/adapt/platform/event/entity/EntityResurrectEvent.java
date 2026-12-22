package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A living entity about to die is saved by a totem of undying in its hand. Cancelling lets it die and keeps the totem.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class EntityResurrectEvent extends CancellableEvent {
  private final LivingRef entity;
  private final Hand hand;

  public EntityResurrectEvent(LivingRef entity, @Nullable Hand hand) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.hand = hand;
  }

  /** The entity being saved. */
  public LivingRef entity() {
    return entity;
  }

  /** Hand holding the totem, or null when the platform does not say. */
  public @Nullable Hand hand() {
    return hand;
  }
}
