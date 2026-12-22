package art.arcane.adapt.platform.event.world;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * A nether portal is about to be built: lit by a player or generated as the far side of a trip. Cancelling builds
 * nothing.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class PortalCreateEvent extends CancellableEvent {
  private final WorldRef world;
  private final List<BlockRef> blocks;
  private final EntityRef entity;

  public PortalCreateEvent(WorldRef world, List<BlockRef> blocks, @Nullable EntityRef entity) {
    this.world = Objects.requireNonNull(world, "world");
    this.blocks = List.copyOf(blocks);
    this.entity = entity;
  }

  /** The world the portal is built in. */
  public WorldRef world() {
    return world;
  }

  /** Every frame and portal block about to be placed, read-only. */
  public List<BlockRef> blocks() {
    return blocks;
  }

  /** The entity that lit or travelled, or null. */
  public @Nullable EntityRef entity() {
    return entity;
  }
}
