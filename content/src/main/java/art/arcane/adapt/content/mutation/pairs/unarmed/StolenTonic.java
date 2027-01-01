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
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Unarmed leading Brewing, first ability: a Sucker Punch rips a beneficial effect off the target and onto you, or brews a
 * weakening effect it carries into its opposite on you.
 */
public final class StolenTonic extends PairAbility<StolenTonic.Config> {
  /** Harmful effects a punch brews into their opposite; Weakness is left out so finishers never feed Strength. */
  private static final Map<Id, Id> BREWED = Map.of(Id.minecraft("slowness"), Id.minecraft("speed"),
      Id.minecraft("mining_fatigue"), Id.minecraft("haste"), Id.minecraft("poison"), Id.minecraft("regeneration"),
      Id.minecraft("blindness"), Id.minecraft("night_vision"));

  public StolenTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().maxTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().brewedTicksByLevel, level) * 50D, 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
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
    PlayerRef player = use.player();
    EffectInstance gained;
    if (best != null) {
      gained = EffectInstance.of(best.type(), Math.min(best.durationTicks(), byLevel(getConfig().maxTicksByLevel, use.level())),
          best.amplifier());
    } else {
      best = reagent(victim);
      if (best == null) {
        return Outcome.MISSED;
      }
      gained = EffectInstance.of(BREWED.get(best.type()), byLevel(getConfig().brewedTicksByLevel, use.level()), 0);
    }
    victim.removeEffect(best.type());
    player.addEffect(EffectInstance.of(gained.type(), lingered(player, gained.durationTicks()), gained.amplifier()));
    Loc chest = player.location().add(0D, 1D, 0D);
    cue(chest, new FxCue(UnarmedDeclarations.cue("stolen_tonic"), UnarmedFx.offset(FxArgs.builder(), chest,
        victim.location().add(0D, 1D, 0D)).color("tint", BrewFx.color(gained.type())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.WITCH, 10, 0.3D, 0.4D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  /** The target's longest effect that brews into an opposite, else null. */
  private static @Nullable EffectInstance reagent(LivingRef victim) {
    EffectInstance best = null;
    for (EffectInstance effect : victim.effects()) {
      if (BREWED.containsKey(effect.type()) && effect.durationTicks() > 0
          && (best == null || effect.durationTicks() > best.durationTicks())) {
        best = effect;
      }
    }
    return best;
  }

  /** {@code ticks} stretched by the player's Lingering Brew. */
  private static int lingered(PlayerRef player, int ticks) {
    BrewingLingering lingering = PairAbility.owned(BrewingLingering.ID, BrewingLingering.class);
    int lingeringLevel = UnarmedKit.learned(BrewingLingering.ID, player);
    if (lingering == null || lingeringLevel <= 0) {
      return ticks;
    }
    return (int) Math.round(ticks * lingering.getPercentBoost(lingeringLevel / (double) lingering.getMaxLevel()));
  }

  @ConfigDescription("A Sucker Punch rips one effect off the target: a buff is stolen, a weakening effect is brewed into its opposite.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most ticks of the effect you take at levels 1, 2 and 3.", impact = "Higher values steal longer effects.")
    int[] maxTicksByLevel = {600, 900, 1200};
    @ConfigDoc(value = "Ticks of the brewed opposite you get at levels 1, 2 and 3, whatever the target carried.", impact = "Higher values brew longer doses.")
    int[] brewedTicksByLevel = {160, 260, 400};

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 11_000L, 7000L};
    }
  }
}
