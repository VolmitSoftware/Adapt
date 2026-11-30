package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.TestPlatform;

/** A mob with a target and a path, for the Blocking ability tests. */
final class ShieldMob extends FakeLiving implements MobRef {
  private LivingRef target;
  private Loc pathedTo;
  private boolean playerCreated;

  ShieldMob(Id type, Loc at) {
    super(type, at);
  }

  /** A hostile zombie at full 20 health, tracked by the host. */
  static ShieldMob zombie(TestPlatform platform, double x, double z) {
    ShieldMob zombie = platform.world().add(new ShieldMob(Id.minecraft("zombie"), new Loc(platform.world(), x, SignatureBench.Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    platform.host().track(zombie);
    return zombie;
  }

  /** A tamed wolf of {@code owner} at full health, tracked by the host. */
  static ShieldMob pet(TestPlatform platform, PlayerRef owner, double x, double z) {
    ShieldMob wolf = platform.world().add(new ShieldMob(Id.minecraft("wolf"), new Loc(platform.world(), x, SignatureBench.Y, z)));
    wolf.trait(EntityTrait.ANIMAL);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
    return wolf;
  }

  /** A player-built iron golem at full 100 health, tracked by the host. */
  static ShieldMob golem(TestPlatform platform, double x, double z) {
    ShieldMob golem = platform.world().add(new ShieldMob(Id.minecraft("iron_golem"), new Loc(platform.world(), x, SignatureBench.Y, z)));
    golem.trait(EntityTrait.GOLEM);
    golem.playerCreated = true;
    golem.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    golem.setHealth(100D);
    platform.host().track(golem);
    return golem;
  }

  Loc pathedTo() {
    return pathedTo;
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
    return playerCreated;
  }

  @Override
  public void setPlayerCreated(boolean created) {
    playerCreated = created;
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
