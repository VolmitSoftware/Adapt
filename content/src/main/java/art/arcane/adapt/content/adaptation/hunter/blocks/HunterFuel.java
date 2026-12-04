package art.arcane.adapt.content.adaptation.hunter.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Hunger points from the food bar. */
public class HunterFuel extends FuelBlock<HunterFuel.Config> {
  public HunterFuel() {
    super(SkillHunter.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("rotten_flesh"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return use.player().foodLevel() >= getConfig().hunger;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int hunger = getConfig().hunger;
    return use.payer().payHungerCost(player, "fuel", hunger, () -> {
      player.setFoodLevel(Math.max(0, player.foodLevel() - hunger));
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("hunger", String.valueOf(getConfig().hunger));
  }

  @ConfigDescription("2 points of hunger.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Hunger points taken per use.", impact = "Higher values cost more food.")
    int hunger = 2;
  }
}
