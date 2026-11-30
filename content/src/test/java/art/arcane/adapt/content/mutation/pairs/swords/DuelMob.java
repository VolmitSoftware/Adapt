package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;

import java.util.UUID;

/** A mob for the duel ability tests that records its target. */
final class DuelMob extends FakeLiving implements MobRef {
  private LivingRef target;
  private Loc pathedTo;

  DuelMob(Id type, Loc at) {
    super(type, at);
  }

  /** A zombie at 20 health in the duel bench world. */
  static DuelMob monster(FakeWorld world, double x, double z) {
    DuelMob mob = world.add(new DuelMob(Id.minecraft("zombie"), new Loc(world, x, 61D, z)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    return mob;
  }

  /** A tamed wolf of the player, or a golem when {@code golem}, in the duel bench world. */
  static DuelMob ally(FakeWorld world, UUID owner, boolean golem, double x, double z) {
    DuelMob ally = world.add(new DuelMob(Id.minecraft(golem ? "iron_golem" : "wolf"), new Loc(world, x, 61D, z)));
    ally.trait(golem ? EntityTrait.GOLEM : EntityTrait.TAMEABLE);
    ally.setTameOwner(owner);
    ally.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    ally.setHealth(20D);
    return ally;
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
