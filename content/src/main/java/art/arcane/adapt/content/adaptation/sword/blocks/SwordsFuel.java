package art.arcane.adapt.content.adaptation.sword.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.item.CarriedTool;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Durability from a sword in a hand or on the hotbar; never breaks the sword. */
public class SwordsFuel extends FuelBlock<SwordsFuel.Config> {
  public SwordsFuel() {
    super(SkillSwords.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return CarriedTool.find(use.player(), ItemKinds::isSword, getConfig().durability) >= 0;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int durability = getConfig().durability;
    int slot = CarriedTool.find(player, ItemKinds::isSword, durability);
    return slot >= 0 && use.payer().payDurabilityCost(player, "fuel", durability, () -> {
      CarriedTool.wear(player, slot, durability);
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("durability", String.valueOf(getConfig().durability));
  }

  @ConfigDescription("5 durability from a sword in your hand or hotbar.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Durability taken from the sword.", impact = "Higher values wear the sword faster.")
    int durability = 5;
  }
}
