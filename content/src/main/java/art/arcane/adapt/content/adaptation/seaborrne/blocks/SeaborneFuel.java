package art.arcane.adapt.content.adaptation.seaborrne.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWater;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Air bubbles from the breath bar; payable only with the player's head under water. */
public class SeaborneFuel extends FuelBlock<SeaborneFuel.Config> {
  private static final int AIR_PER_BUBBLE = 30;

  public SeaborneFuel() {
    super(SkillSeaborne.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("pufferfish"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    PlayerRef player = use.player();
    return SeaborneWater.underwater(player) && player.remainingAir() >= air()
        && player.foodLevel() >= getConfig().hunger;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int air = player.remainingAir();
    if (air < air() || !payHunger(use, getConfig().hunger)) {
      return false;
    }
    player.setRemainingAir(air - air());
    return true;
  }

  private int air() {
    return getConfig().bubbles * AIR_PER_BUBBLE;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("bubbles", String.valueOf(getConfig().bubbles), "hunger", String.valueOf(getConfig().hunger));
  }

  @ConfigDescription("3 air bubbles and 2 points of hunger.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Air bubbles taken per use; a full breath bar holds 10.", impact = "Higher values cost more breath.")
    int bubbles = 3;
    @ConfigDoc(value = "Hunger points taken per use.", impact = "Higher values cost more food.")
    int hunger = 2;
  }
}
