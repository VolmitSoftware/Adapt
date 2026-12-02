package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Axes, second ability: Offer Reroll paid in logs. */
public final class TimberReroll extends PaidReroll<TimberReroll.Config> {
  public TimberReroll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spruce_log"));
  }

  @Override
  protected Id feed() {
    return AdaptParticles.WOODCHIP.type();
  }

  @Override
  protected boolean pays(ItemRef item) {
    return ItemKinds.isLog(item);
  }

  @ConfigDescription("Sneak right-click an enchanting table to reroll its offers for logs.")
  public static class Config extends PaidReroll.Config {
    public Config() {
      costByLevel = new int[]{16, 12, 8};
    }
  }
}
