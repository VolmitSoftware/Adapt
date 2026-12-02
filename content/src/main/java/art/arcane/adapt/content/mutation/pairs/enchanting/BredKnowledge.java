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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Taming, third ability: experience from breeding your animals charges the book in your hand. */
public final class BredKnowledge extends PairAbility<BredKnowledge.Config> {
  public BredKnowledge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityBreedEvent e) {
    if (e.experience() <= 0 || !(e.breeder() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, true, true) == null) {
      return;
    }
    fire(player, null, e.child().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityBreedEvent e = context(EntityBreedEvent.class);
    PlayerRef player = use.player();
    Hand hand = EnchantingPairKit.bookHand(player, true, true);
    if (e == null || hand == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.experience() * getConfig().chargePerExperience
        * byLevel(getConfig().multiplierByLevel, use.level()));
    if (!EnchantingPairKit.charge(player, hand, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, e.child().location().add(0, 0.5D, 0), player, hand, AdaptParticles.XP_GLINT, AdaptParticles.XP_GLINT, null,
        (FxEmitter fx) -> fx.particle(Particles.HEART, 2, 0, 0.3D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience from breeding your animals charges the enchanted book in your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of breeding experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on breeding experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
  }
}
