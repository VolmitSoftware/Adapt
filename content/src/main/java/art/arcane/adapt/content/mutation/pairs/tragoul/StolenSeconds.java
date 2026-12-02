package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * TragOul leading Chronos, first ability: each kill adds time to every beneficial effect on you and pays back part of
 * the damage Borrowed Time still holds against you.
 */
public final class StolenSeconds extends PairAbility<StolenSeconds.Config> {
  private static final Id CLOCK = Id.minecraft("clock");

  public StolenSeconds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().addedMillisByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().repaidByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (killer == null || killer.uuid().equals(victim.uuid()) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, killer.location(), Mutations.farmed(killer, victim),
        victim.location().add(0D, victim.height() * 0.5D, 0D));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int stretched = stretch(player, (int) (byLevel(getConfig().addedMillisByLevel, use.level()) / 50L));
    double repaid = repay(player, byLevel(getConfig().repaidByLevel, use.level()));
    if (stretched <= 0 && repaid <= 0D) {
      return Outcome.MISSED;
    }
    Loc corpse = context(Loc.class);
    if (corpse != null && TragoulCues.flyIn(AdaptApi.platform().host().items().create(CLOCK), corpse, player)) {
      TragoulCues.play(this, corpse, TragOulDeclarations.CUE_STOLEN_SECONDS,
          TragoulCues.toward(corpse, player.location().add(0D, 1D, 0D)).build(), FxPriority.TRANSITION, player,
          (FxEmitter ignored) -> {
          });
      return Outcome.INSTANT;
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.SOUL, 4, 0D, 0.1D, 0D, 0.2D, 0.01D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.3F);
    return Outcome.INSTANT;
  }

  /** Lengthens each beneficial, timed effect on the player by {@code ticks}, never past the cap; the count lengthened. */
  private int stretch(PlayerRef player, int ticks) {
    if (ticks <= 0) {
      return 0;
    }
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<EffectInstance> lengthened = new ArrayList<>();
    for (EffectInstance effect : player.effects()) {
      if (effect.isInfinite() || registries.isInstantEffect(effect.type())
          || registries.effectCategory(effect.type()) != EffectCategory.BENEFICIAL
          || effect.durationTicks() >= getConfig().maxDurationTicks) {
        continue;
      }
      int duration = Math.min(getConfig().maxDurationTicks, effect.durationTicks() + ticks);
      lengthened.add(EffectInstance.of(effect.type(), duration, effect.amplifier()).withAmbient(effect.ambient())
          .withParticles(effect.particles()).withIcon(effect.icon()));
    }
    for (EffectInstance effect : lengthened) {
      ChronosEffectStretch.restore(player, effect);
    }
    return lengthened.size();
  }

  /** Pays off whole pulses of Borrowed Time's debt up to {@code health}; the health paid off. */
  private static double repay(PlayerRef player, double health) {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    Deque<ChronosDebt.DeferredDamage> queue = borrowed == null ? null : borrowed.debt.deferred.get(player.uuid());
    double paid = 0D;
    while (queue != null && !queue.isEmpty()) {
      double pulse = ChronosDebt.pendingPulseAmount(queue);
      if (pulse <= 0D || paid + pulse > health) {
        break;
      }
      ChronosDebt.commitDebtPulse(queue);
      paid += pulse;
    }
    return paid;
  }

  @ConfigDescription("Each kill lengthens your beneficial effects and pays back some Borrowed Time debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time added to each beneficial effect per kill at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep buffs going longer.")
    long[] addedMillisByLevel = {500L, 1_000L, 2_000L};
    @ConfigDoc(value = "Borrowed Time debt paid back per kill at levels 1, 2 and 3, in health.", impact = "Higher values clear the debt faster.")
    double[] repaidByLevel = {0.5D, 1D, 2D};
    @ConfigDoc(value = "Longest an effect can be stretched to, in ticks.", impact = "Keeps kill streaks from making buffs last for ever.")
    int maxDurationTicks = 12_000;
  }
}
