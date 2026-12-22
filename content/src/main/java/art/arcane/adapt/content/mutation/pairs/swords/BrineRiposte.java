package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Swords leading Seaborne, third ability: a riposte hit while you are wet heals you, as Brine Skin would. */
public final class BrineRiposte extends PairAbility<BrineRiposte.Config> {
  public BrineRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = Ripostes.riposteHit(this, e);
    if (combat != null) {
      fire(combat.attacker(), combat.target(), combat.attacker().location(),
          Mutations.farmed(combat.attacker(), combat.target()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    boolean changed = false;
    if (SeaborneWet.isWet(player)) {
      double before = player.health();
      changed = player.remainingAir() < player.maximumAir();
      player.setHealth(Math.min(player.maxHealth(), before + byLevel(getConfig().healByLevel, use.level())));
      player.setRemainingAir(player.maximumAir());
      changed |= player.health() > before;
    }
    LivingRef target = use.target();
    if (target != null && !(target instanceof PlayerRef) && TargetRules.harmable(this, player, target)) {
      changed |= target.addEffect(EffectInstance.of(Id.minecraft("slowness"), byLevel(getConfig().slowTicksByLevel, use.level()), 3));
    }
    if (!changed) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.BRINE_RIPOSTE), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.SPLASH, 12, 0.3D, 0.4D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A riposte slows the attacking creature to a crawl. In water or rain it also restores health and refills your air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a riposte drags a creature down at each rank.", impact = "Longer durations keep the attacker from closing again.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Health restored by a wet riposte at levels 1, 2 and 3; two points make one heart.", impact = "Higher values heal more.")
    double[] healByLevel = {1D, 2D, 3D};
  }
}
