package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Chronos, third ability: a hit that breaks your last Bark Hide stack defers part of what is left of it as
 * Borrowed Time debt, paid back slowly.
 */
public final class GrowthRings extends PairAbility<GrowthRings.Config> {
  public GrowthRings(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stripped_oak_wood"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().deferByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || AxesKit.barkStacks(player) != 1 || e.finalDamage() <= player.absorption()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    ChronosBorrowedTime borrowed = owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    double hit = e == null ? 0D : e.finalDamage();
    if (e == null || borrowed == null || !borrowed.isEnabled() || hit <= 0D) {
      return Outcome.MISSED;
    }
    double rest = Math.max(0D, hit - player.absorption());
    double fraction = byLevel(getConfig().deferByLevel, use.level()) * (rest / hit);
    double before = e.damage();
    borrowed.debt.defer(player, e, fraction, 0D, getConfig().paybackPulses);
    if (e.damage() < before) {
      AxesKit.cue(this, player, AxesDeclarations.CUE_GROWTH_RING, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
      });
    }
    return e.damage() < before ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A hit that breaks your last Bark Hide stack defers part of the rest as Borrowed Time debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the rest of the hit deferred at levels 1, 2 and 3.", impact = "Higher values soften the blow that breaks your bark.")
    double[] deferByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Pulses the deferred damage is paid back over.", impact = "Higher values spread the debt thinner.")
    int paybackPulses = 6;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 20_000L, 20_000L};
    }
  }
}
