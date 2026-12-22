package art.arcane.adapt.platform.event.block;

import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A brewing stand starts a brew. Mutable: brewTicks. */
@ApiStatus.AvailableSince("1.0.0")
public final class BrewingStartEvent extends AdaptEvent {
  private final BlockRef block;
  private int brewTicks;

  public BrewingStartEvent(BlockRef block, int brewTicks) {
    this.block = Objects.requireNonNull(block, "block");
    this.brewTicks = brewTicks;
  }

  /** The brewing stand. */
  public BlockRef block() {
    return block;
  }

  /** Ticks the brew takes; vanilla uses 400. */
  public int brewTicks() {
    return brewTicks;
  }

  /** Changes the brew time; values below 1 become 1. */
  public void setBrewTicks(int brewTicks) {
    this.brewTicks = Math.max(1, brewTicks);
  }
}
