package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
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

/** A mob for the taming ability tests that records its target and where it was told to walk. */
final class PetMob extends FakeLiving implements MobRef {
  private LivingRef target;
  private Loc pathedTo;
  private MobGoalsRef goals;
  private PlayerRef killer;
  private boolean pathless;

  PetMob(Id type, Loc at) {
    super(type, at);
    setAttributeBase(Attributes.MAX_HEALTH, 20D);
  }

  @Override
  public double maxHealth() {
    return attributeValue(Attributes.MAX_HEALTH);
  }

  /** A tamed wolf of {@code owner} at full health, tracked by the host. */
  static PetMob pet(TestPlatform platform, PlayerRef owner, double x, double z) {
    PetMob wolf = animal(platform, Id.minecraft("wolf"), x, z);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.goals = PetGoals.wolf();
    return wolf;
  }

  /** An untamed animal at full 20 health, tracked by the host. */
  static PetMob animal(TestPlatform platform, Id type, double x, double z) {
    PetMob animal = platform.world().add(new PetMob(type, new Loc(platform.world(), x, 61D, z)));
    animal.trait(EntityTrait.ANIMAL);
    animal.setHealth(20D);
    platform.host().track(animal);
    return animal;
  }

  Loc pathedTo() {
    return pathedTo;
  }

  /** Finds no path anywhere from now on, as a mob shut in a pen does. */
  void penIn() {
    pathless = true;
  }

  /** Names {@code player} as this mob's killer, as the server does for its owner's pet kill or their own. */
  void creditKillTo(PlayerRef player) {
    killer = player;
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
    if (pathless) {
      return false;
    }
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
    return goals;
  }
}
