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
 * Swords leading Golemancy, first ability: mobs fighting one of your golems close by are left out of Duelist's
 * Focus's count. The duel's attack bonus holds at every level, its defence only at the top level.
 */
public final class SecondDuel extends PairAbility<SecondDuel.Config> {
  public SecondDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(SwordsDuelistsFocus.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRadiusByLevel, level), 0), 1);
    statLore(v, getConfig().defenceLevel, 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && e.entity() instanceof LivingRef target
        && SwordsKit.isSword(attacker.inventory().mainHand()) && getActiveLevel(attacker) > 0 && widened(attacker)) {
      fire(attacker, target, target.location(), false, e);
      return;
    }
    if (e.entity() instanceof PlayerRef victim && SwordsKit.isSword(victim.inventory().mainHand())
        && getActiveLevel(victim) >= getConfig().defenceLevel && widened(victim)) {
      fire(victim, null, victim.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    boolean defence = use.target() == null;
    if (e == null || (defence && use.level() < getConfig().defenceLevel) || !DuelHelpers.grantDuel(e, player, defence)) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.EXCLUDED_FOE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 4, 0, 0, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  private boolean widened(PlayerRef player) {
    double radius = byLevel(getConfig().golemRadiusByLevel, getActiveLevel(player));
    double reach = radius * radius;
    return DuelHelpers.widenedDuel(player, (LivingRef foe) -> {
      LivingRef fighting = DuelHelpers.targetOf(foe);
      boolean excluded = fighting != null && !fighting.isDead() && DuelHelpers.ownsGolem(player, fighting)
          && fighting.location().sameWorld(foe.location()) && fighting.location().distanceSquared(foe.location()) <= reach;
      if (excluded) {
        FidelityKit.clearMark(SwordsDuelistsFocus.OUTLINE_CHANNEL, foe.uuid().toString(), player);
      }
      return excluded;
    });
  }

  @ConfigDescription("Mobs fighting your golems close by do not break Duelist's Focus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks between a mob and the golem it fights for the mob to be left out of the duel count, at levels 1, 2 and 3.", impact = "Higher values let golems hold mobs further from them.")
    double[] golemRadiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Lowest level at which the widened duel also gives Duelist's Focus's damage reduction.", impact = "Lower values give the defence half sooner.")
    int defenceLevel = 3;
  }
}
