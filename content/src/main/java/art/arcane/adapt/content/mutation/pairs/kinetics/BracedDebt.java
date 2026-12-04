package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

/**
 * Kinetics leading Chronos, second ability: while braced, Borrowed Time pushes more of each hit into later payments.
 * The extra share joins Borrowed Time's own debt, so it is kept over a relog and paid as real damage.
 */
public final class BracedDebt extends PairAbility<BracedDebt.Config> {
  private static final Id CUE_TICK = Id.adapt("kinetics/debt_tick");
  private static final Rgb DEBT = new Rgb(150, 110, 200);
  public BracedDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("comparator"));
    requires(ChronosBorrowedTime.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().deferralByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.damage() > 0D && e.entity() instanceof PlayerRef p && getActiveLevel(p) > 0
        && KineticsKit.braced(p) && share(p) > 0D) {
      fire(p, null, p.location(), false, e);
    }
  }

  /** Turns the braced share of a hit that went through into debt; Borrowed Time finishes its own share. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void finish(EntityDamageEvent e) {
    ChronosBorrowedTime borrowed = borrowed();
    if (borrowed != null && e.entity() instanceof PlayerRef) {
      borrowed.debt.finish(e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef p = use.player();
    ChronosBorrowedTime borrowed = borrowed();
    double share = share(p);
    if (e == null || borrowed == null || share <= 0D) {
      return Outcome.MISSED;
    }
    double extraShare = Math.min(getConfig().maxShare, share * byLevel(getConfig().deferralByLevel, use.level())) - share;
    if (extraShare <= 0D) {
      return Outcome.MISSED;
    }
    double before = e.damage();
    borrowed.debt.defer(p, e, extraShare, 0D, getConfig().pulses);
    if (e.damage() >= before) {
      return Outcome.MISSED;
    }
    cue(p, KineticsKit.cue(CUE_TICK, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    ScreenPort.current().play(p, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.25F, 6).color(DEBT));
    return Outcome.INSTANT;
  }

  private static @Nullable ChronosBorrowedTime borrowed() {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    return borrowed == null || !borrowed.isEnabled() ? null : borrowed;
  }

  private static double share(PlayerRef p) {
    ChronosBorrowedTime borrowed = borrowed();
    return borrowed == null ? 0D : borrowed.deferShare(p);
  }

  @ConfigDescription("While Heavy Frame braces you, Borrowed Time pushes more of each hit into later payments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Borrowed Time's share is deferred at levels 1, 2 and 3.", impact = "Higher values push more of each hit later.")
    double[] deferralByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Most of a hit that can be deferred in all.", impact = "Higher values let a brace defer almost a whole hit.")
    double maxShare = 0.8D;
    @ConfigDoc(value = "Payments the extra deferral is paid back in, one each second.", impact = "Higher values spread the debt thinner.")
    int pulses = 3;
  }
}
