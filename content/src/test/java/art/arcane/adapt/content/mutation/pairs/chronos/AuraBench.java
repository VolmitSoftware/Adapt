package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;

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

  /** Clicks the held bottle on a calf beside the player, which ages it with stored time. */
  static void clickCalf(SignatureBench bench) {
    FakeLiving calf = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().animals().setAge(calf, -24_000);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, calf, Hand.MAIN_HAND, null));
  }

  static PlayerInteractEvent use(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player,
        block == null ? InteractAction.RIGHT_CLICK_AIR : InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, block == null ? null : BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
