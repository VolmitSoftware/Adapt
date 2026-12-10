package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Positions where an ability holds a block it placed for a while and will take back. Every Adapt break, probe and
 * break wave refuses a held position, so no skill can mine a temporary block for its drops, and pistons, explosions and
 * mobs cannot move or take it. Hold a block when it is
 * placed and release it when it goes away, on every path.
 */
@ApiStatus.Experimental
public final class TemporaryBlocks {
  private static final Set<Spot> HELD = ConcurrentHashMap.newKeySet();

  private TemporaryBlocks() {
  }

  public static void hold(BlockRef block) {
    HELD.add(Spot.of(block));
  }

  public static void release(BlockRef block) {
    HELD.remove(Spot.of(block));
  }

  public static boolean isHeld(BlockRef block) {
    return !HELD.isEmpty() && HELD.contains(Spot.of(block));
  }

  public static boolean isHeld(Loc location) {
    return !HELD.isEmpty() && location.world() != null
        && HELD.contains(new Spot(location.world().uid(), location.blockX(), location.blockY(), location.blockZ()));
  }

  private record Spot(UUID world, int x, int y, int z) {
    private static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }
  }
}
