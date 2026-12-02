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
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Seaborne, second ability: experience from fishing charges the enchanted book in your hand. */
public final class CatchEcho extends PairAbility<CatchEcho.Config> {
  public CatchEcho(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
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
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (e.state() != PlayerFishEvent.State.CAUGHT_FISH || e.experience() <= 0 || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, true, true) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerFishEvent e = context(PlayerFishEvent.class);
    PlayerRef player = use.player();
    Hand hand = EnchantingPairKit.bookHand(player, true, true);
    if (e == null || hand == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.experience() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    if (!EnchantingPairKit.charge(player, hand, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, e.hook() == null ? player.location() : e.hook().location(), player, hand, AdaptParticles.TIDE_GLINT, AdaptParticles.XP_GLINT, null,
        (FxEmitter fx) -> fx.particle(Particles.BUBBLE, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience from fishing charges the enchanted book in your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of fishing experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on fishing experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};
  }
}
