package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.ArrayList;

/** The Unarmed moves the ability tests act out on a bench: claps, grapple throws, combos and meditation. */
final class UnarmedMoves {
  private final SignatureBench bench;
  private PlacedBlocks placed;

  UnarmedMoves(SignatureBench bench) {
    this.bench = bench;
  }

  /** A sneaking bare-hand swing at the air: Shockwave Clap's input. */
  PlayerInteractEvent clap() {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** A bare swing at the air, not sneaking. */
  PlayerInteractEvent swing() {
    bench.player.setSneaking(false);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** Gives Seismic Throw, grabs {@code target} with a sneaking hit and hurls it with the next hit. */
  void hurl(FakeLiving target) {
    bench.upgrade("unarmed", SeismicThrow.class, 3);
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, target, 1D, false);
    bench.kit.hit(bench.player, target, 1D, false);
    bench.player.setSneaking(false);
  }

  /** Plays one tick of {@code target}'s flight at {@code velocity}, in the air unless {@code grounded}. */
  void fly(FakeLiving target, Vec3 velocity, boolean grounded) {
    target.setOnGround(grounded);
    target.setVelocity(velocity);
    bench.advance(1);
  }

  /** Gives Unbroken Combo at {@code level} and lands plain hits until the combo holds {@code stacks}. */
  void combo(FakeLiving target, int level, int stacks) {
    bench.upgrade("unarmed", UnbrokenCombo.class, level);
    bench.player.setSneaking(false);
    for (int i = 0; i < stacks; i++) {
      bench.kit.hit(bench.player, target, 1D, false);
    }
  }

  /** Fills Unbroken Combo at {@code level} and lands its sneaking finisher on {@code target}. */
  void finish(FakeLiving target, int level) {
    UnbrokenCombo combo = bench.upgrade("unarmed", UnbrokenCombo.class, level);
    combo(target, level, combo.getMaxStacks(level));
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, target, 1D, false);
    bench.player.setSneaking(false);
  }

  /** {@code target} dies to a bare-hand hit from the player. */
  EntityDeathEvent kill(FakeLiving target) {
    target.setDead(true);
    return bench.adapt.post(new EntityDeathEvent(target, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  /** The player starts punching {@code block} with whatever is in hand. */
  BlockDamageEvent punch(BlockRef block) {
    return bench.adapt.post(new BlockDamageEvent(bench.player, block, bench.player.inventory().mainHand(), false));
  }

  /** Sets {@code type} at the spot and records it as placed by a player. */
  BlockRef place(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    BlockRef block = bench.world.blockAt(x, y, z);
    if (placed == null) {
      placed = PlacedBlocks.install();
    }
    XpProvenance.recordPlacement(block);
    return block;
  }

  /** Drops what the moves installed for the test. */
  void close() {
    if (placed != null) {
      placed.uninstall();
      placed = null;
    }
  }

  /** Sits down empty-handed and lets Meditation settle into a session. */
  void meditate() {
    bench.player.holding(FakeItem.empty());
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(20);
  }
}
