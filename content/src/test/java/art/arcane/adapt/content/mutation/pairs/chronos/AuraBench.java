package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;

/** Bench steps the Time Lord, bottle and rewind ability tests share. */
final class AuraBench {
  private AuraBench() {
  }

  /** Holds a chrono bottle with {@code seconds} stored in the main hand. */
  static void bottle(SignatureBench bench, double seconds) {
    bench.player.holding(ChronoTimeBottle.withStoredSeconds(seconds));
  }

  static double stored(SignatureBench bench) {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().mainHand());
  }

  static PlayerInteractEvent use(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player,
        block == null ? InteractAction.RIGHT_CLICK_AIR : InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, block == null ? null : BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
