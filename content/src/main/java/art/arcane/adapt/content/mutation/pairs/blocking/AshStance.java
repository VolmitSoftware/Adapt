package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.EnumSet;
import java.util.Set;

/** Blocking leading Nether, second ability: Bastion Stance shrugs off fire and lava and puts flames out sooner. */
public final class AshStance extends PairAbility<AshStance.Config> {
  private static final Set<DamageCause> FIRE = EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);

  public AshStance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().quickBurnLevel, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (FIRE.contains(e.cause()) && e.entity() instanceof PlayerRef p && getActiveLevel(p) > 0
        && ShieldAbility.Guard.inStance(p)) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level())));
    if (use.level() >= getConfig().quickBurnLevel && e.cause() == DamageCause.FIRE_TICK) {
      p.setFireTicks(Math.max(0, p.fireTicks() - getConfig().extraBurnTicksSpent));
    }
    GuardFx.cue(this, p.location().add(0, 1D, 0), BlockingDeclarations.CUE_ASH, GuardFx.toward(p.location().direction()),
        FxPriority.AMBIENT, p, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 4, 0, 0.3D, 0.4D, 0.3D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you hold Bastion Stance, fire and lava hurt you less and you stop burning sooner.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of fire and lava damage taken away in the stance at levels 1, 2 and 3.", impact = "Higher values make the stance safer in fire.")
    double[] reductionByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Level from which burning ends twice as fast in the stance.", impact = "Lower values put flames out sooner from an earlier level.")
    int quickBurnLevel = 2;
    @ConfigDoc(value = "Extra burn ticks spent each time burning hurts you in the stance; vanilla burns once a second.", impact = "Higher values end burning sooner.")
    int extraBurnTicksSpent = 20;
  }
}
