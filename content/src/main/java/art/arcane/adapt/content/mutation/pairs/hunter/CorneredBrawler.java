package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Unarmed, first ability: Blood Frenzy's low-health boost, which stands in for Adrenaline, drives your
 * bare-hand hits, and a hit that sets off Blood Frenzy adds Unbroken Combo stacks.
 */
public final class CorneredBrawler extends PairAbility<CorneredBrawler.Config> {
  public CorneredBrawler(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    requires(BloodFrenzy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().boostByLevel, level), 2) + "x", 1);
    statLore(v, byLevel(getConfig().stacksByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && !ItemKinds.isMelee(attack.mainHand())
        && HunterKit.adrenalineBonus(attack.attacker(), attack.attacker().health() / attack.attacker().maxHealth()) > 0D) {
      fire(attack.attacker(), null, null, false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, BloodFrenzy.ID) && HunterKit.level(player, UnbrokenCombo.ID) > 0) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageByEntityEvent punch = context(EntityDamageByEntityEvent.class);
    if (punch != null && punch.damager() == player) {
      double bonus = HunterKit.adrenalineBonus(player, player.health() / player.maxHealth());
      punch.setDamage(punch.damage() * (1D + (bonus * byLevel(getConfig().boostByLevel, use.level()))));
      return Outcome.INSTANT;
    }
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    return combo != null && combo.addStacks(use.player(), byLevel(getConfig().stacksByLevel, use.level()))
        ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Blood Frenzy's low-health boost drives bare-hand hits, and a frenzied hit adds Unbroken Combo stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Blood Frenzy's low-health boost bare-hand hits get at levels 1, 2 and 3.", impact = "Higher values punch harder when hurt.")
    double[] boostByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Combo stacks a frenzied hit adds at levels 1, 2 and 3.", impact = "Higher values chain into finishers faster.")
    int[] stacksByLevel = {2, 3, 4};
  }
}
