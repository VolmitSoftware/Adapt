package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Swords, first ability: sword kills charge the enchanted book in your off hand by the victim's health. */
public final class BloodInk extends PairAbility<BloodInk.Config> {
  public BloodInk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || e.entity() instanceof PlayerRef || !ItemKinds.isSword(killer.inventory().mainHand())
        || getActiveLevel(killer) <= 0 || EnchantingPairKit.bookHand(killer, false, true) == null) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(SwordDuels.maxHealth(e.entity()) * byLevel(getConfig().shareByLevel, use.level()));
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_FEED, e.entity().location().add(0, 1D, 0), player, Hand.OFF_HAND, AdaptParticles.BLOOD_MOTE, AdaptParticles.BLOOD_MOTE, null, EnchantingCues.FEED_LIFT, EnchantingPairKit.NO_EXTRA,
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 3, 0, 0, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword kills charge the enchanted book in your off hand by the victim's maximum health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the victim's maximum health added as charge at levels 1, 2 and 3; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
