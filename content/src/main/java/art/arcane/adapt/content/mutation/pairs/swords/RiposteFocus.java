package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Swords leading Hunter, third ability: a riposte fills your Predator Focus on that attacker at once. On a mutated
 * Hunter line Predator Focus is Apex Predator's ramp.
 */
public final class RiposteFocus extends PairAbility<RiposteFocus.Config> {
  public RiposteFocus(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
    requires(SwordsRiposteWindow.ID, ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fillByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = Ripostes.riposteHit(this, e);
    if (combat != null && apex(combat.attacker()) != null) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    ApexPredator apex = apex(player);
    if (target == null || apex == null) {
      return Outcome.MISSED;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int wanted = Math.max(1, (int) Math.ceil(cap * byLevel(getConfig().fillByLevel, use.level()) - 1.0E-9D));
    int stacks = apex.petHit(player, target);
    for (int step = 0; step < cap && stacks < wanted; step++) {
      int next = apex.petHit(player, target);
      if (next <= stacks) {
        break;
      }
      stacks = next;
    }
    cue(target.location().add(0, target.height() * 0.5D, 0), new FxCue(SwordsPairCues.RIPOSTE_FOCUS, FxArgs.builder().vector("to", player.eyeLocation().position()).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 10, 0.3D, 0.3D, 0.3D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  private static @Nullable ApexPredator apex(PlayerRef player) {
    ApexPredator apex = PairAbility.owned(ApexPredator.ID, ApexPredator.class);
    return apex == null || !apex.isEnabled() || apex.getActiveLevel(player) <= 0 ? null : apex;
  }

  @ConfigDescription("A riposte fills your Predator Focus on the attacker at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the focus stack cap the riposte fills at levels 1, 2 and 3.", impact = "Higher values fill more of the focus.")
    double[] fillByLevel = {0.5D, 0.75D, 1D};
  }
}
