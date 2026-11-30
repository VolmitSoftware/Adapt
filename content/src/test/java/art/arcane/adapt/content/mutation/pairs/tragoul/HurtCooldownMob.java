package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;

/**
 * A zombie with the vanilla hurt cooldown: while it is still invulnerable from its last hit, a new hit only deals what
 * it has above that hit, and nothing when it is not larger.
 */
final class HurtCooldownMob extends FakeLiving {
  private HurtCooldownMob(Loc location) {
    super(Id.minecraft("zombie"), location);
    trait(EntityTrait.MONSTER);
    trait(EntityTrait.ENEMY);
    trait(EntityTrait.UNDEAD);
    trait(EntityTrait.ZOMBIE);
  }

  static HurtCooldownMob zombie(FakeWorld world, double x, double y, double z) {
    return world.add(new HurtCooldownMob(new Loc(world, x, y, z)));
  }

  @Override
  public void damage(double amount, EntityRef source) {
    if (noDamageTicks() > maxNoDamageTicks() / 2) {
      if (amount <= lastHurtAmount()) {
        return;
      }
      double above = amount - lastHurtAmount();
      setLastHurtAmount(amount);
      super.damage(above, source);
      return;
    }
    setLastHurtAmount(amount);
    setNoDamageTicks(maxNoDamageTicks());
    super.damage(amount, source);
  }
}
