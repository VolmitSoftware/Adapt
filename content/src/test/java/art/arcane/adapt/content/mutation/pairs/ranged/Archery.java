package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

/** Bow shots for the Ranged pair tests: a loosed arrow, its entity hit and its block hit, posted in game order. */
final class Archery {
  static final Id BOW = Id.minecraft("bow");
  static final Id ARROW = Id.minecraft("arrow");
  static final double FULL_DRAW_SPEED = 3D;

  private final SignatureBench bench;

  Archery(SignatureBench bench) {
    this.bench = bench;
    bench.player.holding(new FakeItem(BOW, 1));
  }

  void recoveryChance(double percent) throws ReflectiveOperationException {
    Object config = PairAbility.owned(RangedArrowRecovery.ID, RangedArrowRecovery.class).getConfig();
    Field chance = config.getClass().getDeclaredField("hitChance");
    chance.setAccessible(true);
    chance.set(config, new double[]{percent});
  }

  /** Looses an arrow along {@code direction} at {@code force} draw, posting the bow shot then the launch. */
  FakeProjectile loose(float force, Vec3 direction) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ARROW, bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setDamage(2D);
    arrow.setVelocity(direction.normalize().multiply(FULL_DRAW_SPEED * force));
    EntityShootBowEvent shot = bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(),
        new FakeItem(ARROW, 1), arrow, Hand.MAIN_HAND, force, true));
    if (!shot.isCancelled()) {
      bench.adapt.post(new ProjectileLaunchEvent(arrow));
    }
    return arrow;
  }

  /** A fully drawn arrow loosed toward +Z. */
  FakeProjectile loose() {
    return loose(1F, new Vec3(0D, 0D, 1D));
  }

  /** The arrow strikes {@code target} for {@code damage}: the projectile hit, then the damage. */
  EntityDamageByEntityEvent hit(FakeProjectile arrow, FakeLiving target, double damage) {
    arrow.moveTo(target.location().add(0D, 1D, 0D));
    ProjectileHitEvent impact = bench.adapt.post(new ProjectileHitEvent(arrow, target, null, null));
    if (impact.isCancelled()) {
      return null;
    }
    return bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE, ARROW,
        damage, arrow.isCritical(), FinalDamage.IDENTITY));
  }

  /** Sets the player's level in the registered adaptation {@code id} of {@code skill}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Id id, Class<A> type, int level) {
    A adaptation = PairAbility.owned(id, type);
    assertThat(adaptation).isNotNull();
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  /** The arrow strikes the block at {@code pos} on {@code face}, resting just outside that face. */
  ProjectileHitEvent hitBlock(FakeProjectile arrow, BlockPos pos, BlockFace face) {
    BlockRef block = bench.world.blockAt(pos);
    Vec3 out = new Vec3(face.dx(), face.dy(), face.dz()).multiply(0.55D);
    Loc rest = block.center().add(out);
    arrow.moveTo(rest);
    return bench.adapt.post(new ProjectileHitEvent(arrow, null, block, face));
  }
}
