package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;

/** Drives a real Second Chance rewind on a {@link SignatureBench}: a mark where the player stands, then a sneak swap. */
final class RecallKitBench {
  static final Id CLOCK = Id.minecraft("clock");
  private static final int LANDING_TICKS = 5;
  private final SignatureBench bench;

  RecallKitBench(SignatureBench bench) {
    this.bench = bench;
  }

  /** Learns Second Chance at level 1 and leaves a recall mark where the player stands now. */
  void mark() {
    bench.upgrade("chronos", SecondChance.class, 1);
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here));
  }

  /** Walks the player to {@code x}, {@code z} without leaving a mark there. */
  void walkTo(double x, double z) {
    bench.player.moveTo(new Loc(bench.world, x, SignatureBench.Y, z));
  }

  /** Sneaks and swaps hands with a clock to rewind, then lets the rewind land. */
  PlayerSwapHandItemsEvent recall() {
    bench.player.holding(new FakeItem(CLOCK, 1));
    boolean sneaking = bench.player.isSneaking();
    bench.player.setSneaking(true);
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.player.setSneaking(sneaking);
    bench.advance(LANDING_TICKS);
    return swap;
  }

  /** A click on air as the platforms post it: the block use denied, the item use open. */
  PlayerInteractEvent click(InteractAction action) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, action, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
