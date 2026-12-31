package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Swords, first ability: each Apex Predator stack on a target, the ramp that stands in for Predator
 * Focus, raises a finishing threshold: a sword hit that leaves it below that share of its health finishes it.
 */
public final class PatientKill extends PairAbility<PatientKill.Config> {
  public PatientKill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(ApexPredator.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && HunterKit.apex(combat.attacker()) != null
        && HunterKit.level(combat.attacker(), DuelistsVerdict.ID) > 0) {
      fire(combat.attacker(), combat.target(), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    if (e == null || target == null || apex == null || target.maxHealth() <= 0D) {
      return Outcome.MISSED;
    }
    int stacks = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    double threshold = Math.min(byLevel(getConfig().capByLevel, use.level()),
        stacks * byLevel(getConfig().perStackByLevel, use.level()));
    double left = target.health() - e.finalDamage();
    notch(player, target, threshold);
    if (left <= 0D || left > target.maxHealth() * threshold) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + left + 1D);
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(HunterPairCues.PATIENT_FINISH,
            FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.burst(Particles.SWEEP_ATTACK, 2, 0.2D));
    return Outcome.INSTANT;
  }

  /** Marks the finish line on the target's health bar for the hunter alone, where their client draws marks. */
  private void notch(PlayerRef player, LivingRef target, double threshold) {
    MarkPort marks = MarkPort.current();
    if (threshold > 0D && marks.renders(player)) {
      marks.healthBar(HunterFidelity.MARKS, "patient_kill", player, target, threshold, MarkStyle.outline(HunterFidelity.FOCUS),
          getConfig().notchTicks);
    }
  }

  @ConfigDescription("Apex Predator stacks on a target raise a sword finishing threshold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Finishing threshold added per stack at levels 1, 2 and 3. 0.02 is 2% of its health.", impact = "Higher values finish targets earlier in a long fight.")
    double[] perStackByLevel = {0.03D, 0.045D, 0.06D};
    @ConfigDoc(value = "Highest finishing threshold at levels 1, 2 and 3.", impact = "Higher values let stacks finish healthier targets.")
    double[] capByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Ticks the finish line stays on the target's health bar after a hit where clients draw marks.", impact = "Higher values keep it up longer between hits.")
    int notchTicks = 80;
  }
}
