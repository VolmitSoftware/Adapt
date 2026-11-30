package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;

/**
 * Raises a servant into Skeletal Servant's pack as its own raise would, for tests whose fake world cannot spawn a real
 * skeleton: a fake skeleton mob is tagged with its owner and tracked by the pack for {@code ticks}.
 */
public final class ServantTestRaise {
  private static final DataKey<String> OWNER = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);

  private ServantTestRaise() {
  }

  public static ServantTestMob raise(TragoulSkeletalServant pack, PlayerRef owner, Loc at, int ticks) {
    return raise(pack, owner, at, ticks, false);
  }

  /** Raises a servant that never expires when {@code permanent}, as Skeletal Servant does at its top level. */
  public static ServantTestMob raise(TragoulSkeletalServant pack, PlayerRef owner, Loc at, int ticks, boolean permanent) {
    ServantTestMob servant = ((FakeWorld) at.world()).add(new ServantTestMob(Id.minecraft("skeleton"), at));
    servant.trait(EntityTrait.MONSTER);
    servant.trait(EntityTrait.UNDEAD);
    servant.setHealth(20D);
    servant.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("bow"));
    servant.data().set(OWNER, owner.uuid().toString());
    pack.track(owner, servant, 0, ServantRole.GUARD, ServantLifetime.of(ticks, permanent, 72_000, 0D),
        System.currentTimeMillis());
    return servant;
  }

  /** A fake mob that remembers its target and where it was told to walk. */
  public static final class ServantTestMob extends FakeLiving implements MobRef {
    private LivingRef target;
    private Loc pathedTo;

    public ServantTestMob(Id type, Loc at) {
      super(type, at);
    }

    public Loc pathedTo() {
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
}
