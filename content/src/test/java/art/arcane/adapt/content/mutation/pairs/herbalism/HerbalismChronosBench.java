package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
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
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;
import java.util.List;

/** The bench the Herbalism and Chronos abilities share: both skills mutated, a fed player and mobs to aim at. */
final class HerbalismChronosBench implements AutoCloseable {
  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");

  final SignatureBench bench;

  HerbalismChronosBench(Path data) {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillChronos.class));
    bench.kit.mutate("herbalism", "chronos");
    feed(20, 5F);
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.kit.learn("herbalism", "chronos", slot, level);
    return bench.handler("herbalism", "chronos", slot, type);
  }

  void feed(int food, float saturation) {
    bench.player.setFoodLevel(food);
    bench.player.setSaturation(saturation);
  }

  FakeLiving zombie(double x, double z) {
    return mob("zombie", x, z, 20D, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.UNDEAD, EntityTrait.ZOMBIE);
  }

  FakeLiving skeleton(double x, double z) {
    return mob("skeleton", x, z, 20D, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.UNDEAD);
  }

  FakeLiving boss(double x, double z) {
    return mob("warden", x, z, 500D, EntityTrait.MONSTER, EntityTrait.ENEMY);
  }

  FakeLiving cow(double x, double z) {
    return mob("cow", x, z, 10D);
  }

  FakeLiving mob(String type, double x, double z, double health, EntityTrait... traits) {
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)) {
      @Override
      public double maxHealth() {
        return health;
      }
    });
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    mob.setHealth(health);
    bench.platform.host().track(mob);
    return mob;
  }

  FakePlayer other(String name, double x, double z) {
    return bench.platform.player(name, x, SignatureBench.Y, z);
  }

  /** An arrow {@code shooter} looses at {@code x, z}, flying at {@code speed} blocks a tick toward +x. */
  FakeProjectile arrow(FakeLiving shooter, double x, double z, double speed) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, x, SignatureBench.Y + 1D, z)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(speed, 0D, 0D));
    return arrow;
  }

  /** {@code attacker} swings at the bench player; the posted event. */
  EntityDamageByEntityEvent struckBy(FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** Throws a Time Bomb that lands at {@code x, z} and bursts into a Frozen Moment field there. */
  void timeBomb(double x, double z) {
    bench.upgrade("chronos", FrozenMoment.class, 1);
    boolean sneaking = bench.player.isSneaking();
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(AMETHYST_SHARD, 4));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    FakeProjectile shard = bench.player.launched().getLast();
    double y = SignatureBench.Y;
    shard.teleport(new Loc(bench.world, x, y, z), TeleportCause.PLUGIN);
    bench.world.set((int) Math.floor(x), (int) y - 1, (int) Math.floor(z), "stone");
    bench.adapt.post(new ProjectileHitEvent(shard, null,
        bench.world.blockAt((int) Math.floor(x), (int) y - 1, (int) Math.floor(z)), BlockFace.UP));
    bench.player.setSneaking(sneaking);
  }

  Loc at(double x, double z) {
    return new Loc(bench.world, x, SignatureBench.Y, z);
  }

  @Override
  public void close() {
    bench.close();
  }
}
