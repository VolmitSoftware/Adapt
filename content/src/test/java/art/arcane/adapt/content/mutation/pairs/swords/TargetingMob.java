package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;

/** A mob for the Swords ability tests that keeps its target: a monster to fight or a pet of the bench player. */
final class TargetingMob extends FakeLiving implements MobRef {
  private LivingRef target;

  private TargetingMob(Id type, Loc at) {
    super(type, at);
    setAttributeBase(Attributes.MAX_HEALTH, 20D);
    setHealth(20D);
  }

  /** A zombie at full 20 health. */
  static TargetingMob monster(SignatureBench bench, double x, double z) {
    TargetingMob zombie = bench.world.add(new TargetingMob(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, z)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** A tamed wolf of {@code owner}. */
  static TargetingMob pet(SignatureBench bench, PlayerRef owner, double x, double z) {
    TargetingMob wolf = bench.world.add(new TargetingMob(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, z)));
    wolf.trait(EntityTrait.ANIMAL);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    bench.platform.host().track(wolf);
    return wolf;
  }

  /** Sets the original Swords adaptation of {@code type} to {@code level}, as if learned. */
  static <A extends Adaptation<?>> A swordsOriginal(SignatureBench bench, Class<A> type, int level) {
    A original = SkillHost.of(bench.registry.getSkill("swords")).adaptations().stream().filter(type::isInstance)
        .map(type::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("swords").setAdaptation(original, level);
    return original;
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
    return false;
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
