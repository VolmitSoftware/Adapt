package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Blocking, second ability: hits you block with a book in your main hand charge that book. */
public final class HeldKnowledge extends PairAbility<HeldKnowledge.Config> {
  public HeldKnowledge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().experiencePerBlockByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isBlocking() || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, true, false) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int gain = (int) Math.round(byLevel(getConfig().experiencePerBlockByLevel, use.level()) * getConfig().chargePerExperience);
    if (context(EntityDamageByEntityEvent.class) == null || !EnchantingPairKit.charge(player, Hand.MAIN_HAND, gain)) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingCues.handPoint(player, Hand.OFF_HAND), player, Hand.MAIN_HAND, AdaptParticles.STEEL_SPARK, AdaptParticles.GLYPH, null,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hits you block with a shield while an enchanted book is in your main hand charge that book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience each blocked hit counts as at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    int[] experiencePerBlockByLevel = {2, 3, 4};
    @ConfigDoc(value = "Charge each point of that experience gives; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
  }
}
