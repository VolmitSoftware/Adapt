package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.TestPlatform;

/** A mob for the Enchanting ability tests that records its target. */
final class TestMob extends FakeLiving implements MobRef {
  private LivingRef target;

  TestMob(Id type, Loc at) {
    super(type, at);
  }

  /** A mob of {@code type} at full 20 health, in the world and tracked by the host. */
  static TestMob spawn(TestPlatform platform, String type, double x, double z) {
    TestMob mob = platform.world().add(new TestMob(Id.minecraft(type), new Loc(platform.world(), x, 61D, z)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    platform.host().track(mob);
    return mob;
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
    return null;
  }
}
