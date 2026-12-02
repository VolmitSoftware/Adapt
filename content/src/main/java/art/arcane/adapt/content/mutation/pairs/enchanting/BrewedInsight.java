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
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Enchanting leading Brewing, second ability: drinking a potion while an enchanted book is in your other hand
 * charges the book, more for longer potions.
 */
public final class BrewedInsight extends PairAbility<BrewedInsight.Config> {
  public BrewedInsight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsPerChargeByLevel, level) * 1000D, 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Hand other = e.hand() == Hand.OFF_HAND ? Hand.MAIN_HAND : Hand.OFF_HAND;
    if (getActiveLevel(player) <= 0 || Potions.effects(e.item()).isEmpty()
        || !EnchantingPairKit.isChargeableBook(player.inventory().hand(other))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int longest = 0;
    for (EffectInstance effect : Potions.effects(e.item())) {
      longest = Math.max(longest, effect.isInfinite() ? 0 : effect.durationTicks());
    }
    double charges = (longest / 20D) / Math.max(1D, byLevel(getConfig().secondsPerChargeByLevel, use.level()));
    int gain = (int) Math.round(charges * getConfig().echoPerCharge);
    Hand other = e.hand() == Hand.OFF_HAND ? Hand.MAIN_HAND : Hand.OFF_HAND;
    PlayerRef player = use.player();
    if (gain <= 0 || !EnchantingPairKit.charge(player, other, gain)) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingCues.handPoint(player, e.hand()), player, other, AdaptParticles.GLYPH, AdaptParticles.GLYPH, Potions.color(Potions.effects(e.item())),
        (FxEmitter fx) -> fx.particle(Particles.WITCH, 4, 0, 0, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking a potion with an enchanted book in your other hand charges the book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds of potion for one charge at levels 1, 2 and 3.", impact = "Lower values charge books faster.")
    double[] secondsPerChargeByLevel = {30D, 20D, 15D};
    @ConfigDoc(value = "Echo of Knowledge points in one charge; 120 points raise one enchantment a level.", impact = "Higher values charge books faster.")
    double echoPerCharge = 5D;
  }
}
