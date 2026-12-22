package art.arcane.adapt.platform.event.block;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A block is about to catch fire. Cancelling keeps the fire from being placed. */
@ApiStatus.AvailableSince("1.0.0")
public final class BlockIgniteEvent extends CancellableEvent {
  private final BlockRef block;
  private final Cause cause;
  private final PlayerRef player;
  private final EntityRef igniter;

  public BlockIgniteEvent(BlockRef block, Cause cause, @Nullable PlayerRef player, @Nullable EntityRef igniter) {
    this.block = Objects.requireNonNull(block, "block");
    this.cause = Objects.requireNonNull(cause, "cause");
    this.player = player;
    this.igniter = igniter;
  }

  /** The block that becomes fire. */
  public BlockRef block() {
    return block;
  }

  /** What lit it. */
  public Cause cause() {
    return cause;
  }

  /** The player who lit it, or null. */
  public @Nullable PlayerRef player() {
    return player;
  }

  /** The entity that lit it (the player, a fireball, an arrow, lightning), or null. */
  public @Nullable EntityRef igniter() {
    return igniter;
  }

  /**
   * What lit a block. A {@code switch} over this enum needs a default branch: minor releases add constants.
   */
  public enum Cause {
    /** Flint and steel. */
    FLINT,
    /** A fire charge or a fireball. */
    FIREBALL,
    LAVA,
    /** Fire spreading from a burning block. */
    SPREAD,
    LIGHTNING,
    EXPLOSION,
    /** A burning arrow. */
    ARROW,
    /** Anything else. */
    OTHER
  }
}
