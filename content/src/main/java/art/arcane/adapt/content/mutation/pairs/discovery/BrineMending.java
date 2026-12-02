package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryBetterMending;
import art.arcane.adapt.content.adaptation.discovery.XpMending;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

/** Discovery leading Seaborne, third ability: Better Mending repairs more per experience point while you are wet. */
public final class BrineMending extends PairAbility<BrineMending.Config> {
  private Subscription mendHook = Subscription.NONE;

  public BrineMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(multiplier(level), 2) + "x", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    mendHook = DiscoveryBetterMending.PRESSES.before(this, (PlayerRef player) -> mend(player, PressChain.PRESSED));
  }

  @Override
  public void unregister() {
    mendHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (XpMending.isPress(e) && e.player().isSneaking()
        && BindingRoute.vanilla(e.player(), DiscoveryDeclarations.BETTER_MENDING)) {
      mend(e.player(), e);
    }
  }

  private void mend(PlayerRef player, Object context) {
    if (getActiveLevel(player) > 0 && SeaborneWet.isWet(player)) {
      fire(player, null, player.location(), false, context);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    DiscoveryBetterMending mending = PairAbility.owned(DiscoveryBetterMending.ID, DiscoveryBetterMending.class);
    PlayerRef player = use.player();
    int mendingLevel = mending == null ? 0 : mending.getActiveLevel(player);
    if ((e == null && context(PressChain.Pressed.class) == null) || mendingLevel <= 0) {
      return Outcome.MISSED;
    }
    // This press cancels the click, so it stands in for Unity Prime's top-level mend when Unity Prime is held.
    UnityPrime prime = PairAbility.owned(UnityPrime.ID, UnityPrime.class);
    boolean primed = prime != null && UnityPrime.covers(mending, player);
    Adaptation<?> owner = primed ? prime : mending;
    XpMending.Rates rates = mending.rates(primed ? mending.getMaxLevel() : mendingLevel);
    XpMending.Rates wet = new XpMending.Rates(rates.repairPerXp() * multiplier(use.level()), rates.maxXpSpend(), rates.cooldownTicks());
    if (XpMending.mend(owner, player, wet, e).outcome() != XpMending.Outcome.MENDED) {
      return Outcome.MISSED;
    }
    cue(player, FxCue.of(DiscoveryDeclarations.CUE_MEND_DROPLETS), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.BUBBLE, 10, 0.4D));
    return Outcome.INSTANT;
  }

  double multiplier(int level) {
    return Math.max(1D, byLevel(getConfig().multiplierByLevel, level));
  }

  @ConfigDescription("Better Mending repairs more per experience point while you are wet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Repair per experience point multiplier at levels 1, 2 and 3.", impact = "Higher values repair more for the same experience.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
  }
}
