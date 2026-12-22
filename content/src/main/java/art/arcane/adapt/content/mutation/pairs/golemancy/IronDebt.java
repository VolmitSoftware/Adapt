package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Golemancy leading Chronos, third ability: each repayment pulse of Borrowed Time is charged, in part or whole, to your
 * nearest golem instead of you. A golem never drops below a floor of its health this way; what it cannot take comes
 * back to you.
 */
public final class IronDebt extends PairAbility<IronDebt.Config> {
  private static final Id PAID = Id.minecraft("generic");
  private static final Id TICK = Id.minecraft("block.comparator.click");
  private static final double THREAD_HEIGHT = 1.0D;

  private Subscription split = Subscription.NONE;

  public IronDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
    requires(ChronosBorrowedTime.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    split.cancel();
    split = ChronosBorrowedTime.onPulse(this::take);
  }

  @Override
  public void unregister() {
    split.cancel();
    split = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().floorFraction, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** What the player still takes of one repayment pulse. */
  private double take(PlayerRef player, double pulse) {
    if (!isEnabled() || pulse <= 0D || getActiveLevel(player) <= 0) {
      return pulse;
    }
    Pulse offered = new Pulse(pulse);
    fire(player, null, player.location(), false, offered);
    return offered.kept;
  }

  @Override
  public Outcome run(BlockUse use) {
    Pulse offered = context(Pulse.class);
    if (offered == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    GolemHandle payer = Golems.nearest(Golems.near(owner, byLevel(getConfig().radiusByLevel, use.level()),
        (GolemHandle h) -> room(h.entity()) > 0D), owner.location());
    if (payer == null) {
      return Outcome.MISSED;
    }
    MobRef golem = payer.entity();
    double owed = offered.pulse * byLevel(getConfig().shareByLevel, use.level());
    double paid = Math.min(owed, room(golem));
    if (paid <= 0D) {
      return Outcome.MISSED;
    }
    offered.kept = offered.pulse - paid;
    AdaptApi.scheduler().runEntity(golem, () -> golem.damage(paid, PAID));
    Loc top = golem.location().add(0D, golem.height(), 0D);
    Vec3 toOwner = owner.location().add(0D, THREAD_HEIGHT, 0D).position().subtract(top.position());
    cue(top, new FxCue(GolemancyDeclarations.CUE_IRON_DEBT, FxArgs.builder().vector("to", toOwner).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F), 5, toOwner.x() * 0.5D, toOwner.y() * 0.5D,
                toOwner.z() * 0.5D, 0.3D, 0D)
            .sound(TICK, 0.4F, 1.2F));
    return Outcome.QUIET;
  }

  /** Health the golem can lose before it reaches its floor. */
  private double room(MobRef golem) {
    return golem.health() - golem.maxHealth() * getConfig().floorFraction;
  }

  /** One repayment pulse offered to the ability; {@code kept} is what the player still takes. */
  private static final class Pulse {
    private final double pulse;
    private double kept;

    private Pulse(double pulse) {
      this.pulse = pulse;
      this.kept = pulse;
    }
  }

  @ConfigDescription("Your nearest golem pays much of each Borrowed Time repayment pulse in your place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each repayment pulse charged to the golem at levels 1, 2 and 3.", impact = "Higher values put more of the debt on the golem.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks from you within which a golem pays at levels 1, 2 and 3.", impact = "Higher values let farther golems pay.")
    double[] radiusByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Share of its maximum health a golem always keeps.", impact = "Higher values keep paying golems healthier.")
    double floorFraction = 0.2D;
  }
}
