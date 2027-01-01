package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Unarmed leading Swords, third ability: a Battering Charge hit hamstrings its target and stops a sprinting player. */
public final class LowTackle extends PairAbility<LowTackle.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public LowTackle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef victim
        && UnarmedKit.sprintPunch(player) && getActiveLevel(player) > 0) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().slowTicksByLevel, use.level());
    if (!UnarmedFx.effect(victim, AdaptIds.Effects.HAMSTRUNG, ticks, getConfig().slowAmplifier)) {
      victim.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
    }
    if (victim instanceof PlayerRef runner && runner.isSprinting()) {
      runner.setSprinting(false);
    }
    cue(victim.location().add(0D, 0.3D, 0D), FxCue.of(UnarmedDeclarations.cue("low_tackle")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 8, 0.3D, 0.1D, 0.3D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Battering Charge hit slows its target as Hamstring would and stops a sprinting player.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Slowness at levels 1, 2 and 3.", impact = "Higher values keep the runner down longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Slowness amplifier, as Hamstring applies it.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
