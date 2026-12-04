package art.arcane.adapt.content.adaptation.pickaxe.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.item.CarriedTool;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Durability from a pickaxe in a hand or on the hotbar; never breaks the pickaxe. */
public class PickaxesFuel extends FuelBlock<PickaxesFuel.Config> {
  public PickaxesFuel() {
    super(SkillPickaxes.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return CarriedTool.find(use.player(), ItemKinds::isPickaxe, getConfig().durability) >= 0;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int durability = getConfig().durability;
    int slot = CarriedTool.find(player, ItemKinds::isPickaxe, durability);
    return slot >= 0 && use.payer().payDurabilityCost(player, "fuel", durability, () -> {
      CarriedTool.wear(player, slot, durability);
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("durability", String.valueOf(getConfig().durability));
  }

  @ConfigDescription("5 durability from a pickaxe in your hand or hotbar.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Durability taken from the pickaxe.", impact = "Higher values wear the pickaxe faster.")
    int durability = 5;
  }
}
