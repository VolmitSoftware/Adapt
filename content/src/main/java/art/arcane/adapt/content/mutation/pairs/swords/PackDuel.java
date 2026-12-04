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
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;

/**
 * Swords leading Taming, second ability: a foe busy fighting one of your pets is left out of Duelist's Focus's
 * count, so the duel holds against the one foe left for you.
 */
public final class PackDuel extends PairAbility<PackDuel.Config> {
  public PackDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(SwordsDuelistsFocus.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petRadiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && SwordsKit.isSword(attacker.inventory().mainHand())
        && e.entity() instanceof LivingRef && getActiveLevel(attacker) > 0 && widened(attacker)) {
      fire(attacker, (LivingRef) e.entity(), e.entity().location(), false, e);
      return;
    }
    if (e.entity() instanceof PlayerRef victim && SwordsKit.isSword(victim.inventory().mainHand())
        && getActiveLevel(victim) > 0 && widened(victim)) {
      fire(victim, null, victim.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !DuelHelpers.grantDuel(e, player, use.target() == null)) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.EXCLUDED_FOE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 4, 0, 0, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  private boolean widened(PlayerRef player) {
    double radius = byLevel(getConfig().petRadiusByLevel, getActiveLevel(player));
    double reach = radius * radius;
    return DuelHelpers.widenedDuel(player, (LivingRef foe) -> {
      LivingRef fighting = DuelHelpers.targetOf(foe);
      boolean excluded = fighting != null && player.uuid().equals(fighting.tameOwner()) && !fighting.isDead()
          && fighting.location().sameWorld(player.location())
          && fighting.location().distanceSquared(player.location()) <= reach;
      if (excluded) {
        FidelityKit.clearMark(SwordsDuelistsFocus.OUTLINE_CHANNEL, foe.uuid().toString(), player);
      }
      return excluded;
    });
  }

  @ConfigDescription("Foes busy fighting your pets do not break Duelist's Focus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a pet may fight a foe for that foe to be left out of the duel count, at levels 1, 2 and 3.", impact = "Higher values let pets hold foes further away.")
    double[] petRadiusByLevel = {8D, 12D, 16D};
  }
}
