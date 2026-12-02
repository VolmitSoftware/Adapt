package art.arcane.adapt.testkit;

import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory world data keyed by world and position, so placement provenance is stored and read back the way the
 * platform stores it. Install it after the core starts: closing a {@link TestAdapt} clears the ports.
 */
public final class FakePlacements implements WorldDataPort {
  private final Map<Spot, Placement> placements = new ConcurrentHashMap<>();
  private final Map<Spot, UUID> owners = new ConcurrentHashMap<>();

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
    return placements.get(Spot.of(block));
  }

  @Override
  public void setPlacement(BlockRef block, Placement placement) {
    if (placement == null) {
      clearPlacement(block);
      return;
    }
    placements.put(Spot.of(block), placement);
  }

  @Override
  public void clearPlacement(BlockRef block) {
    placements.remove(Spot.of(block));
  }

  @Override
  public UUID blockOwner(BlockRef block) {
    return owners.get(Spot.of(block));
  }

  @Override
  public void setBlockOwner(BlockRef block, UUID owner) {
    if (owner == null) {
      owners.remove(Spot.of(block));
    } else {
      owners.put(Spot.of(block), owner);
    }
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world() == null ? null : block.world().uid(), block.pos());
    }
  }
}
