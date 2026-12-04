package art.arcane.adapt.content.adaptation.blocking.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Durability from the held shield, off hand first, worn the way the guard adaptations wear it; never breaks it. */
public class BlockingFuel extends FuelBlock<BlockingFuel.Config> {
  public BlockingFuel() {
    super(SkillBlocking.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("anvil"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    PlayerRef player = use.player();
    ItemRef shield = BlockingShields.preferred(player);
    return BlockingShields.held(this, player) && BlockingShields.isShield(shield)
        && !shield.isUnbreakable() && shield.maxDamage() - shield.damage() > getConfig().durability;
  }

  @Override
  public boolean pay(FuelUse use) {
    PlayerRef player = use.player();
    int durability = getConfig().durability;
    return use.payer().payDurabilityCost(player, "fuel", durability, () -> {
      BlockingShields.wear(this, player, durability);
      return true;
    });
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("durability", String.valueOf(getConfig().durability));
  }

  @ConfigDescription("10 shield durability.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Durability taken from the shield.", impact = "Higher values wear the shield faster.")
    int durability = 10;
  }
}
