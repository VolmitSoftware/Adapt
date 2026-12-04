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
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Stealth, second ability: experience collected while Shadowmeld hides you charges the off hand book. */
public final class HiddenStudy extends PairAbility<HiddenStudy.Config> {
  public HiddenStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_candle"));
    requires(StealthShadowmeld.ID);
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
  public void on(PlayerExpChangeEvent e) {
    PlayerRef player = e.player();
    if (e.amount() <= 0 || !EnchantingPairKit.melded(player) || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, false, true) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerExpChangeEvent e = context(PlayerExpChangeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.amount() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, player.location().add(0, 0.3D, 0), player, Hand.OFF_HAND, AdaptParticles.SHADE, AdaptParticles.SHADE, null,
        (FxEmitter fx) -> fx.particle(Particles.SMOKE, 3, 0, 0, 0, 0.2D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience you collect while Shadowmeld hides you charges the enchanted book in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 1D;
    @ConfigDoc(value = "Multiplier on hidden experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
  }
}
