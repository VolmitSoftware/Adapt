package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A world data store that remembers block placements, so a test's placed blocks read as player-placed. */
public final class PlacedBlocks implements WorldDataPort {
  private final Map<BlockPos, Placement> placements = new ConcurrentHashMap<>();
  private final WorldDataPort previous;

  private PlacedBlocks(WorldDataPort previous) {
    this.previous = previous;
  }

  /** Installs a fresh store in place of the current one. */
  public static PlacedBlocks install() {
    PlacedBlocks store = new PlacedBlocks(AdaptPorts.get(WorldDataPort.class, null));
    AdaptPorts.install(WorldDataPort.class, store);
    return store;
  }

  /** Puts back the store that was there before. */
  public void uninstall() {
    if (previous == null) {
      AdaptPorts.uninstall(WorldDataPort.class);
    } else {
      AdaptPorts.install(WorldDataPort.class, previous);
    }
  }

  @Override
  public double reportEarnings(BlockRef block) {
    return 1D;
  }

  @Override
  public double getEarningsMultiplier(BlockRef block) {
    return 1D;
  }

  @Override
  public Placement placement(BlockRef block) {
    return placements.get(block.pos());
  }

  @Override
  public void setPlacement(BlockRef block, Placement placement) {
    placements.put(block.pos(), placement);
  }

  @Override
  public void clearPlacement(BlockRef block) {
    placements.remove(block.pos());
  }

  @Override
  public UUID blockOwner(BlockRef block) {
    return null;
  }

  @Override
  public void setBlockOwner(BlockRef block, UUID owner) {
  }
}
