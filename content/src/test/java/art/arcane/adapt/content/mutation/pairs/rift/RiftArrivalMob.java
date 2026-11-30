package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;

/** A mob for the Rift arrival tests: a fake living body that answers the mob calls with nothing. */
final class RiftArrivalMob extends FakeLiving implements MobRef {
  private LivingRef target;
  private Loc pathedTo;

  RiftArrivalMob(Id type, Loc at) {
    super(type, at);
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
    pathedTo = destination;
    return true;
  }

  @Override
  public boolean hasPath() {
    return pathedTo != null;
  }

  @Override
  public void stopPathing() {
    pathedTo = null;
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
