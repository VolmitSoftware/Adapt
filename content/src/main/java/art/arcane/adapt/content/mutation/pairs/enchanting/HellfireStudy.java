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
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Nether, third ability: experience you gain charges the enchanted book in your hand. */
public final class HellfireStudy extends PairAbility<HellfireStudy.Config> {
  public HellfireStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    PlayerRef player = e.player();
    if (e.amount() <= 0 || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, true, false) == null) {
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
    if (!EnchantingPairKit.charge(player, Hand.MAIN_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_FEED, player.location().add(0, 0.3D, 0), player, Hand.MAIN_HAND, AdaptParticles.EMBER, AdaptParticles.EMBER, null, EnchantingCues.FEED_LIFT, EnchantingPairKit.NO_EXTRA,
        (FxEmitter fx) -> fx.particle(Particles.SMALL_FLAME, 3, 0, 0, 0, 0.2D, 0.01D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience you gain charges the enchanted book in your main hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
  }
}
