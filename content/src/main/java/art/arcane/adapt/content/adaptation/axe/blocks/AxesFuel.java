package art.arcane.adapt.content.adaptation.axe.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.item.CarriedTool;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Durability from an axe in a hand or on the hotbar; never breaks the axe. */
public class AxesFuel extends FuelBlock<AxesFuel.Config> {
  public AxesFuel() {
    super(SkillAxes.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return CarriedTool.find(use.player(), ItemKinds::isAxe, getConfig().durability) >= 0;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int durability = getConfig().durability;
    int slot = CarriedTool.find(player, ItemKinds::isAxe, durability);
    return slot >= 0 && use.payer().payDurabilityCost(player, "fuel", durability, () -> {
      CarriedTool.wear(player, slot, durability);
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("durability", String.valueOf(getConfig().durability));
  }

  @ConfigDescription("5 durability from an axe in your hand or hotbar.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Durability taken from the axe.", impact = "Higher values wear the axe faster.")
    int durability = 5;
  }
}
