package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting leading Taming, third ability: experience from breeding your animals charges the book in your hand. */
public final class BredKnowledge extends PairAbility<BredKnowledge.Config> {
  private static final Id WHEAT = Id.minecraft("wheat");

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
    Loc back = e.child().location().add(0D, e.child().height(), 0D);
    Vec3 mother = e.mother().location().position().subtract(back.position());
    Vec3 father = e.father().location().position().subtract(back.position());
    ParticleSpec wheat = Particles.itemCrack(AdaptApi.platform().host().items().create(WHEAT, 1));
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_BRED_FEED, back, player, hand, null, null, null,
        EnchantingCues.FEED_LIFT, (FxArgs.Builder args) -> args.entity("mother", e.mother().uuid()).entity("father", e.father().uuid()),
        EnchantingPairKit.feedFallback(back, EnchantingPairKit.bookPoint(player, hand == Hand.MAIN_HAND
            ? player.inventory().heldSlot() : EnchantingPairKit.OFF_HAND_SLOT), (FxEmitter fx) -> fx
            .particle(wheat, 2, mother.x(), mother.y() + 0.1D, mother.z(), 0.15D, 0.02D)
            .particle(wheat, 2, father.x(), father.y() + 0.1D, father.z(), 0.15D, 0.02D)));
    EnchantingPairKit.packFeed(this, back, player, hand, EnchantingCues.FEED_LIFT);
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
