package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Discovery leading Unarmed, first ability: World Armor's bonus also hardens your fists, so each point of armor it
 * gives adds bare hand damage.
 */
public final class StoneKnuckles extends PairAbility<StoneKnuckles.Config> {
  public StoneKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(perPoint(level), 2), 1);
    statLore(v, Format.f(cap(level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef victim
        && player.inventory().mainHand().isEmpty() && getActiveLevel(player) > 0 && PairFinds.worldArmor(player) > 0D) {
      fire(player, victim, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double bonus = Math.min(cap(use.level()), PairFinds.worldArmor(use.player()) * perPoint(use.level()));
    if (e == null || bonus <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + bonus);
    return Outcome.INSTANT;
  }

  double perPoint(int level) {
    return Math.max(0D, byLevel(getConfig().damagePerPointByLevel, level));
  }

  double cap(int level) {
    return Math.max(0D, byLevel(getConfig().capByLevel, level));
  }

  @ConfigDescription("World Armor's bonus adds bare hand damage for each point of armor it gives.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare hand damage per World Armor point at levels 1, 2 and 3.", impact = "Higher values make punches in rock hit harder.")
    double[] damagePerPointByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Most extra damage per punch at levels 1, 2 and 3.", impact = "Higher values raise the ceiling.")
    double[] capByLevel = {3D, 4D, 5D};
  }
}
