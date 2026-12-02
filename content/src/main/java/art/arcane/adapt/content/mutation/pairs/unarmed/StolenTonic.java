package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ParryTonic;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Unarmed leading Brewing, first ability: a Sucker Punch rips a beneficial effect off the target and onto you. */
public final class StolenTonic extends PairAbility<StolenTonic.Config> {
  public StolenTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().maxTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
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
    EffectInstance best = null;
    for (EffectInstance effect : victim.effects()) {
      if (ChronosOvertime.BENEFICIAL.contains(effect.type()) && effect.durationTicks() > 0
          && (best == null || effect.durationTicks() > best.durationTicks())) {
        best = effect;
      }
    }
    if (best == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = Math.min(best.durationTicks(), byLevel(getConfig().maxTicksByLevel, use.level()));
    BrewingLingering lingering = PairAbility.owned(BrewingLingering.ID, BrewingLingering.class);
    int lingeringLevel = UnarmedKit.learned(BrewingLingering.ID, player);
    if (lingering != null && lingeringLevel > 0) {
      ticks = (int) Math.round(ticks * lingering.getPercentBoost(lingeringLevel / (double) lingering.getMaxLevel()));
    }
    victim.removeEffect(best.type());
    player.addEffect(EffectInstance.of(best.type(), ticks, best.amplifier()));
    Loc chest = player.location().add(0D, 1D, 0D);
    cue(chest, new FxCue(UnarmedDeclarations.cue("stolen_tonic"), UnarmedFx.offset(FxArgs.builder(), chest,
        victim.location().add(0D, 1D, 0D)).color("tint", ParryTonic.vialColor(best.type())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.WITCH, 10, 0.3D, 0.4D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Sucker Punch rips one beneficial effect off the target and puts it on you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most ticks of the effect you take at levels 1, 2 and 3.", impact = "Higher values steal longer effects.")
    int[] maxTicksByLevel = {600, 900, 1200};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
