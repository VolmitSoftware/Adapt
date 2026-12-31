package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Hunter leading Golemancy, third ability: Blood Frenzy's low-health boost, which stands in for Adrenaline, reads the
 * lower of your health and your nearest golem's, and drives your melee hits.
 */
public final class IronAdrenaline extends PairAbility<IronAdrenaline.Config> {

  public IronAdrenaline(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().weightByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && attack.target() instanceof LivingRef target) {
      fire(attack.attacker(), target, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    List<GolemHandle> golems = HunterKit.golems(player, byLevel(getConfig().reachByLevel, use.level()));
    if (e == null || golems.isEmpty()) {
      return Outcome.MISSED;
    }
    MobRef golem = golems.getFirst().entity();
    double own = fraction(player);
    double weighted = 1D - ((1D - fraction(golem)) * byLevel(getConfig().weightByLevel, use.level()));
    double extra = HunterKit.adrenalineBonus(player, Math.min(own, weighted)) - HunterKit.adrenalineBonus(player, own);
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + extra));
    cue(golem.location().add(0D, golem.height(), 0D), FxCue.of(HunterPairCues.IRON_ADRENALINE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .burst(Particles.CRIT, 4, 0.3D));
    return Outcome.INSTANT;
  }

  private static double fraction(LivingRef living) {
    return living.maxHealth() <= 0D ? 1D : Math.max(0D, Math.min(1D, living.health() / living.maxHealth()));
  }

  @ConfigDescription("Blood Frenzy's low-health boost reads the lower of your health and your nearest golem's for your hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far your golem may be at levels 1, 2 and 3, in blocks.", impact = "Higher values count golems farther away.")
    double[] reachByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Weight of the golem's missing health at levels 1, 2 and 3.", impact = "Higher values let a hurt golem drive your hits harder.")
    double[] weightByLevel = {0.5D, 0.75D, 1D};
  }
}
