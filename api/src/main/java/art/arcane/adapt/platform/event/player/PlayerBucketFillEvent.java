package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A player is about to fill an empty bucket from a fluid source or a powder snow block. Cancelling keeps the bucket
 * empty and the source in place.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerBucketFillEvent extends PlayerEvent {
  private final BlockRef block;
  private final Id fluid;

  public PlayerBucketFillEvent(PlayerRef player, BlockRef block, Id fluid) {
    super(player);
    this.block = Objects.requireNonNull(block, "block");
    this.fluid = Objects.requireNonNull(fluid, "fluid");
  }

  /** The block being taken. */
  public BlockRef block() {
    return block;
  }

  /** What fills the bucket: minecraft:water, minecraft:lava or minecraft:powder_snow. */
  public Id fluid() {
    return fluid;
  }
}
