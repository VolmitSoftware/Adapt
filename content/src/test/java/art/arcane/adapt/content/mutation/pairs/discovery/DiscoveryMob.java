package art.arcane.adapt.content.mutation.pairs.discovery;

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

/** A mob for the Discovery ability tests: a target, a path and a line of sight they can set. */
final class DiscoveryMob extends FakeLiving implements MobRef {
  private LivingRef target;
  private Loc pathedTo;
  private PlayerRef killer;

  DiscoveryMob(Id type, Loc at) {
    super(type, at);
  }

  /** A hostile zombie at full 20 health, tracked by the host. */
  static DiscoveryMob zombie(SignatureBench bench, double x, double z) {
    DiscoveryMob zombie = bench.world.add(new DiscoveryMob(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** A tame wolf of {@code owner} at full 20 health, tracked by the host. */
  static DiscoveryMob pet(SignatureBench bench, PlayerRef owner, double x, double z) {
    DiscoveryMob wolf = bench.world.add(new DiscoveryMob(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, z)));
    wolf.trait(EntityTrait.ANIMAL);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    bench.platform.host().track(wolf);
    return wolf;
  }

  Loc pathedTo() {
    return pathedTo;
  }

  void setKiller(PlayerRef killer) {
    this.killer = killer;
  }

  @Override
  public PlayerRef killer() {
    return killer;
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
