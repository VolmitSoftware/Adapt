package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Stealth, third ability: Executioner's Edge, which Duelist's Verdict carries on a mutated line, takes
 * a creature that cannot see you as a finishing target at a higher share of its health.
 */
public final class BlindSide extends PairAbility<BlindSide.Config> {
  public BlindSide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(SwordsExecutionersEdge.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraThresholdByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    DuelistsVerdict verdict = SwordsKit.verdict();
    int level = getActiveLevel(player);
    if (level <= 0 || verdict == null || SwordsKit.level(player, SwordsExecutionersEdge.ID) <= 0
        || verdict.finishing(target) || SwordDuels.countEngaged(player, SwordsKit.DUEL_RADIUS) != 1) {
      return;
    }
    double maxHealth = SwordDuels.maxHealth(target);
    double threshold = getConfig().executionThreshold + byLevel(getConfig().extraThresholdByLevel, level);
    if (maxHealth <= 0D || target.health() / maxHealth > threshold || !Sightlines.unseen(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    DuelistsVerdict verdict = SwordsKit.verdict();
    int verdictLevel = verdict == null ? 0 : verdict.getActiveLevel(use.player());
    if (hit == null || target == null || verdictLevel <= 0) {
      return Outcome.MISSED;
    }
    hit.setDamage(hit.damage() * (1D + verdict.getFinishingBonus(verdictLevel)));
    cue(target.location().add(0, 1, 0), SwordsExecutionersEdge.executeCue(false, Rgb.of(0x2A2A35), use.player().location().direction()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 10, 0.2D, 0.3D, 0.2D, 0.2D, 0D)
        .particle(Particles.SMOKE, 4, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Executioner's Edge takes a creature that has not seen you at a higher health share.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of max health added to the finishing threshold at levels 1, 2 and 3.", impact = "Higher values let unseen finishing blows come in sooner.")
    double[] extraThresholdByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Executioner's Edge's own finishing threshold as a share of max health; keep it at Duelist's Verdict's value.", impact = "Higher values move the whole earlier window up.")
    double executionThreshold = 0.30D;
  }
}
