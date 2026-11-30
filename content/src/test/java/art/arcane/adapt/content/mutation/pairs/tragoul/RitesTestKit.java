package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;

/** Killing blows and hunting mobs for the tests of abilities that answer a Last Rites save. */
final class RitesTestKit {
  private RitesTestKit() {
  }

  /** A blow far past the bench player's health. */
  static EntityDamageEvent lethal(SignatureBench bench) {
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 50D, FinalDamage.IDENTITY));
  }

  /** A hostile zombie at {@code x, z} that hunts the bench player. */
  static Hunter hunter(SignatureBench bench, double x, double z) {
    Hunter hunter = bench.world.add(new Hunter(new Loc(bench.world, x, SignatureBench.Y, z)));
    hunter.trait(EntityTrait.MONSTER);
    hunter.trait(EntityTrait.ENEMY);
    hunter.setHealth(20D);
    hunter.setTarget(bench.player);
    bench.platform.host().track(hunter);
    return hunter;
  }

  static final class Hunter extends FakeLiving implements MobRef {
    private LivingRef target;

    Hunter(Loc at) {
      super(Id.minecraft("zombie"), at);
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
}
