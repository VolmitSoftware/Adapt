package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A player is about to scoop a creature (fish, axolotl, tadpole) into a water bucket. Cancelling leaves it in the
 * world.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerBucketEntityEvent extends PlayerEvent {
  private final EntityRef entity;
  private final ItemRef bucket;

  public PlayerBucketEntityEvent(PlayerRef player, EntityRef entity, ItemRef bucket) {
    super(player);
    this.entity = Objects.requireNonNull(entity, "entity");
    this.bucket = Objects.requireNonNull(bucket, "bucket");
  }

  /** The creature. */
  public EntityRef entity() {
    return entity;
  }

  /** The bucket item the player holds. */
  public ItemRef bucket() {
    return bucket;
  }
}
