package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;

/** The bench the Herbalism and Axes abilities share: both skills mutated, Sundering Cleave and an axe in hand. */
final class HerbalismAxesBench implements AutoCloseable {
  static final double SWING = 4D;

  final SignatureBench bench;
  final SunderingCleave cleave;

  HerbalismAxesBench(Path data) {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAxes.class));
    bench.kit.mutate("herbalism", "axes");
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    bench.kit.learn("herbalism", "axes", slot, level);
    return bench.handler("herbalism", "axes", slot, type);
  }

  void feed(int food, float saturation) {
    bench.player.setFoodLevel(food);
    bench.player.setSaturation(saturation);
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

  /** The bench player swings the axe into {@code target}; Sundering Cleave sweeps the arc. */
  EntityDamageByEntityEvent swing(FakeLiving target) {
    return bench.kit.hit(bench.player, target, SWING, false);
  }

  FakePlayer other(String name, double x, double z) {
    return bench.platform.player(name, x, SignatureBench.Y, z);
  }

  @Override
  public void close() {
    bench.close();
  }
}
