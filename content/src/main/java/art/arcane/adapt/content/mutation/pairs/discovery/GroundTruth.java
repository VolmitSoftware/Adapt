package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Swords, third ability: World Armor's bonus counts for more while you fight one foe alone, as
 * Duelist's Focus does.
 */
public final class GroundTruth extends WorldArmorBonus<GroundTruth.Config> {
  public GroundTruth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(multiplier(level), 2), 1);
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    if (SwordDuels.countEngaged(player, getConfig().engageRadius) != 1) {
      return 0D;
    }
    return PairFinds.worldArmor(player) * (multiplier(level) - 1D);
  }

  @Override
  protected Rgb moteTint() {
    return Rgb.of(0xB3D5EA);
  }

  double multiplier(int level) {
    return Math.max(1D, byLevel(getConfig().multiplierByLevel, level));
  }

  @ConfigDescription("World Armor's bonus counts for more while you fight one foe alone.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "World Armor multiplier in a duel at levels 1, 2 and 3.", impact = "Higher values make you harder to hurt one on one.")
    double[] multiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Radius in which foes count toward the duel, in blocks.", impact = "Higher values need a wider empty space for a duel.")
    double engageRadius = 8D;

    public Config() {
      updateMillis = 1000L;
    }
  }
}
