package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * A zombie with the vanilla hurt cooldown: while it is still invulnerable from its last hit, a new hit only deals what
 * it has above that hit, and nothing when it is not larger. Armor and a raised shield act after the cooldown, as they
 * do on the server.
 */
public final class HurtCooldownMob extends FakeLiving {
  private double reduction;
  private boolean blocking;

  private HurtCooldownMob(Loc location) {
    super(Id.minecraft("zombie"), location);
    trait(EntityTrait.MONSTER);
    trait(EntityTrait.ENEMY);
    trait(EntityTrait.UNDEAD);
    trait(EntityTrait.ZOMBIE);
  }

  public static HurtCooldownMob zombie(FakeWorld world, double x, double y, double z) {
    return world.add(new HurtCooldownMob(new Loc(world, x, y, z)));
  }

  /** Takes {@code share} off every hit, the way armor, Resistance and Protection do together. */
  public HurtCooldownMob reduce(double share) {
    reduction = share;
    return this;
  }

  /** Raises a shield that stops every hit. */
  public HurtCooldownMob block() {
    blocking = true;
    return this;
  }

  /** Runs {@code ticks} server ticks of the hurt cooldown. */
  public void tick(int ticks) {
    setNoDamageTicks(Math.max(0, noDamageTicks() - ticks));
  }

  @Override
  public void damage(double amount, EntityRef source) {
    if (noDamageTicks() > maxNoDamageTicks() / 2) {
      if (amount <= lastHurtAmount()) {
        return;
      }
      double above = amount - lastHurtAmount();
      setLastHurtAmount(amount);
      land(above, source);
      return;
    }
    setLastHurtAmount(amount);
    setNoDamageTicks(maxNoDamageTicks());
    land(amount, source);
  }

  private void land(double amount, EntityRef source) {
    if (blocking) {
      return;
    }
    super.damage(amount * (1D - reduction), source);
  }
}
