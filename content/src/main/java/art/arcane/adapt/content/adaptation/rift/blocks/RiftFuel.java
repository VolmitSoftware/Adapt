package art.arcane.adapt.content.adaptation.rift.blocks;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.content.adaptation.rift.RiftPearls;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/** Plain ender pearls from anywhere in the inventory; bound and taglocked pearls are never spent. */
public class RiftFuel extends FuelBlock<RiftFuel.Config> {
  public RiftFuel() {
    super(SkillRift.ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ender_pearl"));
  }

  @Override
  public boolean canPay(FuelUse use) {
    return RiftPearls.plainPearls(use.player()) >= getConfig().pearls;
  }

  @Override
  public boolean pay(FuelUse use) {
    return RiftPearls.payPlainPearls(use.payer(), use.player(), "fuel", getConfig().pearls);
  }

  @Override
  public Map<String, String> phraseValues() {
    return Map.of("pearls", String.valueOf(getConfig().pearls));
  }

  @ConfigDescription("1 ender pearl.")
  public static class Config extends FuelBlock.Config {
    @ConfigDoc(value = "Ender pearls taken per use.", impact = "Higher values cost more pearls.")
    int pearls = 1;
  }
}
