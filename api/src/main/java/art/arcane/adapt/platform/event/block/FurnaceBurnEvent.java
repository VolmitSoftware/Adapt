package art.arcane.adapt.platform.event.block;

import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * A furnace, smoker or blast furnace lights by burning one item from its fuel slot. Mutable: cancelled (the fuel is
 * not spent and the furnace stays unlit).
 */
@ApiStatus.AvailableSince("1.0.0")
public class FurnaceBurnEvent extends CancellableEvent {
  private final BlockRef block;
  private final ItemRef fuel;
  private final int burnTime;

  public FurnaceBurnEvent(BlockRef block, ItemRef fuel, int burnTime) {
    this.block = Objects.requireNonNull(block, "block");
    this.fuel = Objects.requireNonNull(fuel, "fuel");
    this.burnTime = burnTime;
  }

  /** The furnace, smoker or blast furnace. */
  public BlockRef block() {
    return block;
  }

  /** The fuel item being burned. */
  public ItemRef fuel() {
    return fuel;
  }

  /** Ticks the fuel keeps the furnace lit. */
  public int burnTime() {
    return burnTime;
  }
}
