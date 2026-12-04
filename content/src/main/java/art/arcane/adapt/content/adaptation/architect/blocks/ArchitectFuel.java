package art.arcane.adapt.content.adaptation.architect.blocks;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Blocks from one carried stack; a block that carries its contents is never spent. */
public class ArchitectFuel extends FuelBlock<ArchitectFuel.Config> {
  public ArchitectFuel() {
    super(SkillArchitect.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("stone_bricks"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return slot(use.player().inventory()) >= 0;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int slot = slot(inventory);
    if (slot < 0) {
      return false;
    }
    int amount = getConfig().amount;
    ItemRef unit = inventory.item(slot).copy();
    unit.setAmount(1);
    return use.payer().payItemCost(player, "fuel", unit, amount, () -> {
      ItemRef current = inventory.item(slot);
      if (!ItemKinds.isItem(current) || !current.type().equals(unit.type()) || current.amount() < amount) {
        return false;
      }
      current.setAmount(current.amount() - amount);
      inventory.setItem(slot, current);
      return true;
    });
  }

  private int slot(PlayerInventoryRef inventory) {
    int amount = getConfig().amount;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (ItemKinds.isItem(item) && item.amount() >= amount && AdaptApi.platform().host().items().isBlock(item.type())
          && !ArchitectDemolition.keepsContentsInItem(item.type())) {
        return slot;
      }
    }
    return -1;
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("amount", String.valueOf(getConfig().amount));
  }

  @ConfigDescription("4 blocks of one kind from your inventory.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Blocks taken from one carried stack per use.", impact = "Higher values cost more blocks.")
    int amount = 4;
  }
}
