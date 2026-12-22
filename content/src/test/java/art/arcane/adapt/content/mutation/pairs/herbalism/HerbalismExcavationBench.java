package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The bench the Herbalism and Excavation abilities share: both skills mutated, a shovel in hand and mobs to hit. */
final class HerbalismExcavationBench implements AutoCloseable {
  static final int Y = SignatureBench.Y;
  private static final Id SNOWBALL = Id.minecraft("snowball");

  final SignatureBench bench;

  HerbalismExcavationBench(Path data) {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillExcavation.class));
    bench.kit.mutate("herbalism", "excavation");
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.kit.learn("herbalism", "excavation", slot, level);
    return bench.handler("herbalism", "excavation", slot, type);
  }

  /** Earthen Gut at {@code level} with Iron Stomach and Landshaper under it. */
  EarthenGut gut(int level) {
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.upgrade("excavation", Landshaper.class, 1);
    return learn(AbilitySlot.FIRST, level, EarthenGut.class);
  }

  void hurler() {
    ExcavationClodHurler hurler = (ExcavationClodHurler) bench.registry.getAdaptation(ExcavationClodHurler.ID);
    bench.profile.getData().getSkillLine("excavation").setAdaptation(hurler, 5);
  }

  FakeLiving zombie(double x, double z, double health) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, Y, z);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    zombie.setHealth(health);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** Breaks the natural block at {@code x, y, z} as the player through the protection host. */
  BlockRef dig(int x, int y, int z, String type) {
    BlockRef block = bench.world.set(x, y, z, type).blockAt(x, y, z);
    bench.platform.protection().attemptBreak(bench.player, block);
    return block;
  }

  List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  /** The clod reaches {@code target} and hits it there. */
  void land(ProjectileRef ball, FakeLiving target) {
    ((FakeProjectile) ball).moveTo(target.location().add(0D, 1D, 0D));
    bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
  }

  EntityDamageByEntityEvent struckBy(EntityRef attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  void floor(String type, int fromZ, int toZ) {
    for (int z = fromZ; z <= toZ; z++) {
      for (int x = -2; x <= 2; x++) {
        bench.world.set(x, Y - 1, z, type);
      }
    }
  }

  Loc at(double x, double z) {
    return new Loc(bench.world, x, Y, z);
  }

  @Override
  public void close() {
    bench.close();
  }
}
