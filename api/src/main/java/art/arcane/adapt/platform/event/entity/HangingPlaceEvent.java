package art.arcane.adapt.platform.event.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A painting, item frame or leash knot is about to be placed. Cancelling removes it before it appears. */
@ApiStatus.AvailableSince("1.0.0")
public final class HangingPlaceEvent extends CancellableEvent {
  private final EntityRef entity;
  private final PlayerRef player;
  private final BlockRef block;

  public HangingPlaceEvent(EntityRef entity, @Nullable PlayerRef player, BlockRef block) {
    this.entity = Objects.requireNonNull(entity, "entity");
    this.player = player;
    this.block = Objects.requireNonNull(block, "block");
  }

  /** The hanging entity. */
  public EntityRef entity() {
    return entity;
  }

  /** The player placing it, or null. */
  public @Nullable PlayerRef player() {
    return player;
  }

  /** The block it hangs on. */
  public BlockRef block() {
    return block;
  }
}
