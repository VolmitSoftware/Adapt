package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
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
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Golemancy leading Chronos, third ability: while one of your golems is close, part of what Borrowed Time would hold
 * back as debt is paid from the golem's health instead, never taking the golem below a floor.
 */
public final class GolemCollateral extends PairAbility<GolemCollateral.Config> {
  private static final Id PAID = Id.minecraft("generic");

  public GolemCollateral(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
    requires(ChronosBorrowedTime.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().golemFloor, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef owner) || e.damage() <= 0D || getActiveLevel(owner) <= 0) {
      return;
    }
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    if (borrowed != null && borrowed.isEnabled() && borrowed.deferShare(owner) > 0D) {
      fire(owner, null, owner.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef owner = use.player();
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    if (e == null || borrowed == null) {
      return Outcome.MISSED;
    }
    GolemHandle collateral = Golems.nearest(Golems.near(owner, getConfig().radius, (GolemHandle h) -> true), owner.location());
    if (collateral == null) {
      return Outcome.MISSED;
    }
    MobRef golem = collateral.entity();
    double room = golem.health() - golem.maxHealth() * getConfig().golemFloor;
    double owed = e.damage() * borrowed.deferShare(owner) * byLevel(getConfig().shareByLevel, use.level());
    double paid = Math.min(owed, room);
    if (paid <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() - paid);
    AdaptApi.scheduler().runEntity(golem, () -> golem.damage(paid, PAID));
    Loc top = golem.location().add(0, golem.height(), 0);
    cue(top, GolemCues.tether(top, owner.location().add(0, 1.0D, 0), AdaptParticles.CLOCK_TICK.type()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.burst(Particles.SOUL, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While one of your golems is close, part of your Borrowed Time debt is paid from its health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the debt Borrowed Time would hold back that the golem pays instead, at levels 1, 2 and 3.", impact = "Higher values put more of the debt on golems.")
    double[] shareByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Share of its maximum health a golem always keeps.", impact = "Higher values keep paying golems healthier.")
    double golemFloor = 0.25D;
    @ConfigDoc(value = "Blocks from you within which a golem pays.", impact = "Higher values let farther golems pay.")
    double radius = 8D;
  }
}
