package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A crossbow is about to load at the end of its draw. Cancelling leaves it unloaded and keeps the ammunition. Mutable:
 * projectile, cancelled.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class EntityLoadCrossbowEvent extends CancellableEvent {
  private final LivingRef entity;
  private final ItemRef crossbow;
  private final Hand hand;
  private ItemRef projectile;

  public EntityLoadCrossbowEvent(LivingRef entity, ItemRef crossbow, Hand hand) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.crossbow = Objects.requireNonNull(crossbow, "crossbow");
    this.hand = Objects.requireNonNull(hand, "hand");
  }

  /** The entity loading the crossbow. */
  public LivingRef entity() {
    return entity;
  }

  /** The crossbow being loaded. */
  public ItemRef crossbow() {
    return crossbow;
  }

  /** Hand holding the crossbow. */
  public Hand hand() {
    return hand;
  }

  /** The replacement projectile set by a handler, or null to load what vanilla would. */
  public @Nullable ItemRef projectile() {
    return projectile;
  }

  /**
   * Loads this item instead of the ammunition vanilla would take. The platform writes it into the crossbow's charged
   * projectiles and takes nothing from the inventory; the caller removes the item it hands over.
   */
  public void setProjectile(ItemRef item) {
    this.projectile = Objects.requireNonNull(item, "item");
  }
}
