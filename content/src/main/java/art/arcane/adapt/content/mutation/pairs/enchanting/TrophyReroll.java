package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Enchanting leading Hunter, second ability: Offer Reroll paid with the materials Trophy Skinner drops. */
public final class TrophyReroll extends PaidReroll<TrophyReroll.Config> {
  private static final Set<Id> TROPHIES = Set.of(Id.minecraft("gunpowder"), Id.minecraft("bone"), Id.minecraft("rotten_flesh"),
      Id.minecraft("string"), Id.minecraft("blaze_powder"), Id.minecraft("ender_pearl"), Id.minecraft("redstone"),
      Id.minecraft("porkchop"), Id.minecraft("leather"));

  public TrophyReroll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  protected Id feed() {
    return AdaptParticles.BONE_DUST.type();
  }

  @Override
  protected boolean pays(ItemRef item) {
    return TROPHIES.contains(item.type());
  }

  @ConfigDescription("Sneak right-click an enchanting table to reroll its offers for Trophy Skinner materials.")
  public static class Config extends PaidReroll.Config {
    public Config() {
      costByLevel = new int[]{3, 2, 1};
    }
  }
}
