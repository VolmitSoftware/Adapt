package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;

/** Bench steps the Stasis Field and Time Bomb ability tests share. */
final class StasisBench {
  static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");
  static final Id MAGIC = Id.minecraft("magic");
  /** Frozen Moment's field at level 1: 10 seconds. */
  static final int FIELD_TICKS = 200;

  private StasisBench() {
  }

  /** Learns Frozen Moment, which carries Stasis Field and Time Bomb once Chronos is mutated. */
  static FrozenMoment learnFrozenMoment(SignatureBench bench) {
    return bench.upgrade("chronos", FrozenMoment.class, 1);
  }

  /** Throws a Frozen Moment shard that lands at {@code x, y, z} and opens a field there. */
  static void cast(SignatureBench bench, double x, double y, double z) {
    learnFrozenMoment(bench);
    boolean sneaking = bench.player.isSneaking();
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(AMETHYST_SHARD, 4));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    FakeProjectile shard = bench.player.launched().getLast();
    shard.teleport(new Loc(bench.world, x, y, z), TeleportCause.PLUGIN);
    bench.world.set((int) Math.floor(x), (int) Math.floor(y) - 1, (int) Math.floor(z), "stone");
    bench.adapt.post(new ProjectileHitEvent(shard, null,
        bench.world.blockAt((int) Math.floor(x), (int) Math.floor(y) - 1, (int) Math.floor(z)), BlockFace.UP));
    bench.player.setSneaking(sneaking);
  }

  static EntityDamageByEntityEvent hit(SignatureBench bench, FakeLiving target, EntityRef damager, DamageCause cause,
                                       Id type, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, damager, damager, cause, type, damage, false,
        FinalDamage.IDENTITY));
  }
}
