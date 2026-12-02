package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Excavation, third ability: Offer Reroll paid in clay balls or mud. */
public final class EarthenReroll extends PaidReroll<EarthenReroll.Config> {
  private static final Id CLAY_BALL = Id.minecraft("clay_ball");
  private static final Id MUD = Id.minecraft("mud");

  public EarthenReroll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
  }

  @Override
  protected Id feed() {
    return AdaptParticles.DIRT_CLOD.type();
  }

  @Override
  protected boolean pays(ItemRef item) {
    return CLAY_BALL.equals(item.type()) || MUD.equals(item.type());
  }

  @ConfigDescription("Sneak right-click an enchanting table to reroll its offers for clay balls or mud.")
  public static class Config extends PaidReroll.Config {
    public Config() {
      costByLevel = new int[]{4, 3, 2};
    }
  }
}
