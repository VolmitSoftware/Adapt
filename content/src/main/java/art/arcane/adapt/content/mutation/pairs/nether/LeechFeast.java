package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Herbalism, third ability: food Blaze Leech gives you gets Herbalist's Hippo's bonus too, so a fight
 * in the fire keeps you fed.
 */
public final class LeechFeast extends LeechAbility<LeechFeast.Config> {
  public LeechFeast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_porkchop"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().hippoShareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int bonus = (int) Math.round(hippoBonus(player) * byLevel(getConfig().hippoShareByLevel, use.level()));
    if (bonus <= 0 || player.foodLevel() >= 20) {
      return Outcome.MISSED;
    }
    HerbalismHungryHippo.feed(player, bonus);
    return Outcome.INSTANT;
  }

  /** Herbalist's Hippo's bonus at the player's level of it: two plus that level. */
  static int hippoBonus(PlayerRef player) {
    HerbalismHungryHippo hippo = PairAbility.owned(HerbalismHungryHippo.ID, HerbalismHungryHippo.class);
    return 2 + (hippo == null || !hippo.isEnabled() ? 0 : hippo.getActiveLevel(player));
  }

  @ConfigDescription("Food from Blaze Leech also gets Herbalist's Hippo's bonus.")
  public static class Config extends LeechAbility.Config {
    @ConfigDoc(value = "Share of Herbalist's Hippo's bonus each feed adds, at levels 1, 2 and 3.", impact = "Higher values keep you fuller.")
    double[] hippoShareByLevel = {0.5D, 0.75D, 1D};
  }
}
