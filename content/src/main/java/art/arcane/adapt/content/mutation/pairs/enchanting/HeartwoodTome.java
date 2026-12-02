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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Axes, first ability: every log you chop charges the enchanted book in your off hand. */
public final class HeartwoodTome extends PairAbility<HeartwoodTome.Config> {
  public HeartwoodTome(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().chargePerLogByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isLog(e.block().type())
        || EnchantingPairKit.bookHand(player, false, true) == null) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, byLevel(getConfig().chargePerLogByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, use.center(), player, Hand.OFF_HAND, AdaptParticles.BARK, AdaptParticles.GLYPH, null,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 3, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Chopping logs charges the enchanted book in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each log adds to the off hand book at levels 1, 2 and 3; 120 charge raises one enchantment a level.", impact = "Higher values fill books with fewer logs.")
    int[] chargePerLogByLevel = {2, 3, 4};
  }
}
