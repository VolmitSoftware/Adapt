package art.arcane.adapt.content.adaptation.sword.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Durability from the sword in the main hand; never breaks the sword. */
public class SwordsFuel extends FuelBlock<SwordsFuel.Config> {
  public SwordsFuel() {
    super(SkillSwords.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    ItemRef sword = use.player().inventory().mainHand();
    return ItemKinds.isSword(sword) && !sword.isUnbreakable() && sword.maxDamage() - sword.damage() > getConfig().durability;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int durability = getConfig().durability;
    return use.payer().payDurabilityCost(player, "fuel", durability, () -> {
      ItemWear.damage(player, EquipmentSlot.MAIN_HAND, durability);
      return true;
    });
  }

  @ConfigDescription("5 durability from your sword.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Durability taken from the sword.", impact = "Higher values wear the sword faster.")
    int durability = 5;
  }
}
