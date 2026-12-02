package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;

/** A mob for the agility ability tests that records its target. */
final class AgilityMob extends FakeLiving implements MobRef {
  final AgilityGoals goals = new AgilityGoals();
  private static final Id FALL = Id.minecraft("fall");
  private LivingRef target;

  AgilityMob(Id type, Loc at) {
    super(type, at);
  }

  /** A mob of {@code type} with 20 health at {@code x}, {@code z} on the bench floor, tracked by the host. */
  static AgilityMob at(SignatureBench bench, String type, double x, double z) {
    AgilityMob mob = bench.world.add(new AgilityMob(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  /** Golems ignore the fall damage type, as the game's fall_damage_immune tag makes them. */
  @Override
  public void damage(double amount, Id damageType) {
    if (FALL.equals(damageType) && type().path().endsWith("golem")) {
      return;
    }
    super.damage(amount, damageType);
  }

  @Override
  public LivingRef target() {
    return target;
  }

  @Override
  public void setTarget(LivingRef target) {
    this.target = target;
  }

  @Override
  public boolean isAware() {
    return true;
  }

  @Override
  public void setAware(boolean aware) {
  }

  @Override
  public boolean pathTo(Loc destination, double speed) {
    return true;
  }

  @Override
  public boolean hasPath() {
    return false;
  }

  @Override
  public void stopPathing() {
  }

  @Override
  public void lookAt(Loc target) {
  }

  @Override
  public boolean rangedAttack(LivingRef target) {
    return false;
  }

  @Override
  public boolean isPlayerCreated() {
    return false;
  }

  @Override
  public void setPlayerCreated(boolean created) {
  }

  @Override
  public int weatheringStage() {
    return 0;
  }

  @Override
  public boolean isWaxed() {
    return false;
  }

  @Override
  public void setWeathering(int stage, boolean waxed) {
  }

  @Override
  public CopperGolemState copperGolemState() {
    return CopperGolemState.IDLE;
  }

  @Override
  public void setCopperGolemState(CopperGolemState state) {
  }

  @Override
  public void setBurnsInDaylight(boolean burns) {
  }

  @Override
  public MobGoalsRef goals() {
    return goals;
  }
}
