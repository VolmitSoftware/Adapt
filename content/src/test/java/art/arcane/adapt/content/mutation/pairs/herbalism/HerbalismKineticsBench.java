package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;

/** The bench the Herbalism and Kinetics abilities share: both skills, Iron Stomach, Comet, Lancer and a fed player. */
final class HerbalismKineticsBench implements AutoCloseable {
  final SignatureBench bench;
  final Lancer lancer;
  final Comet comet;

  HerbalismKineticsBench(Path data) {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillKinetics.class));
    bench.kit.mutate("herbalism", "kinetics");
    bench.upgrade("herbalism", IronStomach.class, 1);
    comet = bench.upgrade("kinetics", Comet.class, 1);
    lancer = bench.upgrade("kinetics", Lancer.class, 1);
    feed(20, 5F);
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.kit.learn("herbalism", "kinetics", slot, level);
    return bench.handler("herbalism", "kinetics", slot, type);
  }

  void feed(int food, float saturation) {
    bench.player.setFoodLevel(food);
    bench.player.setSaturation(saturation);
  }

  double food() {
    return bench.player.foodLevel() + bench.player.saturation();
  }

  void mace() {
    bench.player.holding(FakeItem.of("mace"));
  }

  void spear() {
    FakeItem spear = FakeItem.of("iron_spear");
    bench.player.holding(lancer.isLance(spear) ? spear : FakeItem.of("trident"));
  }

  void sword() {
    bench.player.holding(FakeItem.of("iron_sword"));
  }

  FakeLiving zombie(double x, double z) {
    return mob("zombie", x, z, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.UNDEAD, EntityTrait.ZOMBIE);
  }

  FakeLiving mob(String type, double x, double z, EntityTrait... traits) {
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)));
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  /** The bench player takes a melee hit from {@code attacker}; the posted event. */
  EntityDamageByEntityEvent struckBy(FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** The bench player strikes {@code target} in melee, with no pre-attack event, as on Spigot. */
  EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return bench.kit.hit(bench.player, target, damage, false);
  }

  /** The bench player strikes {@code target} as Paper and the mod loaders post it: pre-attack first, then the hit. */
  EntityDamageByEntityEvent attack(FakeLiving target, double damage) {
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, target, true));
    return hit(target, damage);
  }

  /** The bench player runs {@code blocks} toward +z in one tick from where they stand. */
  PlayerMoveEvent run(double blocks) {
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, blocks);
    bench.player.moveTo(to);
    return bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  FakePlayer other(String name, double x, double z) {
    return bench.platform.player(name, x, SignatureBench.Y, z);
  }

  @Override
  public void close() {
    bench.close();
  }
}
