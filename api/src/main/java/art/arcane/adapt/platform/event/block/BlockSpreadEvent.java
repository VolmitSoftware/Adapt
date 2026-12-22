package art.arcane.adapt.platform.event.block;

import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A block spreads to another: fire, grass, mycelium, vines, mushrooms, sculk. Cancelling keeps the target unchanged.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class BlockSpreadEvent extends CancellableEvent {
  private final BlockRef block;
  private final BlockRef source;
  private final BlockStateRef newState;

  public BlockSpreadEvent(BlockRef block, BlockRef source, BlockStateRef newState) {
    this.block = Objects.requireNonNull(block, "block");
    this.source = Objects.requireNonNull(source, "source");
    this.newState = Objects.requireNonNull(newState, "newState");
  }

  /** The block about to change. */
  public BlockRef block() {
    return block;
  }

  /** The block it spreads from. */
  public BlockRef source() {
    return source;
  }

  /** The state the target takes. */
  public BlockStateRef newState() {
    return newState;
  }
}
