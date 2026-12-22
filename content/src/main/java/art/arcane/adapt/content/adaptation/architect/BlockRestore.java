package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;

/** Puts saved blocks back later, a few a tick, where nothing has taken their spot since. */
public final class BlockRestore {
  private BlockRestore() {
  }

  /** A block to put back: where, and the state it had. */
  public record Saved(BlockRef block, BlockStateRef state) {
  }

  /**
   * Rebuilds {@code blocks} after {@code delayTicks}, at most {@code perTick} a tick in list order, each on its own
   * region's thread. A spot that is no longer air stays as it is; while {@code owner} is online every rebuild must pass
   * their block place protection.
   */
  public static void schedule(PlayerRef owner, List<Saved> blocks, int delayTicks, int perTick) {
    int pace = Math.max(1, perTick);
    for (int index = 0; index < blocks.size(); index++) {
      Saved saved = blocks.get(index);
      long delay = Math.max(1L, delayTicks) + (index / pace);
      AdaptApi.scheduler().runAt(saved.block().location(), () -> restore(owner, saved), delay);
    }
  }

  static boolean restore(PlayerRef owner, Saved saved) {
    BlockRef block = saved.block();
    if (!block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4) || !block.isAir()) {
      return false;
    }
    if (owner.isOnline() && !ProtectionProbes.attemptBlockPlaceProbe(owner, block)) {
      return false;
    }
    block.setState(saved.state(), true);
    return true;
  }
}
