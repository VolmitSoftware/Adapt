package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.kinetics.KineticsShred;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Kinetics, second ability: Comet's smash, which stands in for Breachwright, strips more armor from
 * ravagers, wardens and other big game while you hold Apex Predator, which stands in for Big Game Hunter.
 */
public final class BigGameBreach extends PairAbility<BigGameBreach.Config> {
  private final KineticsShred shred = new KineticsShred(this);

  public BigGameBreach(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ApexPredator.ID, Comet.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stripByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!KineticsWindburst.smashLands(e.originalResult(), e.result()) || !(e.entity() instanceof PlayerRef player)
        || e.target() == null || !HunterBigGameHunter.isLargeQuarry(e.target()) || getActiveLevel(player) <= 0
        || HunterKit.apex(player) == null || HunterKit.level(player, Comet.ID) <= 0) {
      return;
    }
    fire(player, e.target(), null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Comet comet = PairAbility.owned(Comet.ID, Comet.class);
    LivingRef target = use.target();
    if (comet == null || target == null || !canPVE(use.player(), target)) {
      return Outcome.MISSED;
    }
    int level = comet.getActiveLevel(use.player());
    double extra = byLevel(getConfig().stripByLevel, use.level()) - 1D;
    KineticsShred.Cut cut = new KineticsShred.Cut(comet.getArmorShred(level) * extra,
        comet.getToughnessShred(level) * extra, comet.getShredTicks(level));
    AdaptApi.scheduler().runEntity(target, () -> shred.apply(target, cut));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), FxCue.of(HunterPairCues.BIG_GAME_BREACH), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
        .burst(Particles.CRIT, 8, 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Comet's smash strips more armor from big game while you hold Apex Predator.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Comet's armor strip big game takes at levels 1, 2 and 3.", impact = "Higher values leave big game with less armor.")
    double[] stripByLevel = {1.25D, 1.5D, 2D};
  }
}
