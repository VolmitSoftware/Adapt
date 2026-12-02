package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Pickaxe, first ability: while you burn, ore you mine comes out smelted, and from the top level
 * ancient debris comes out as netherite scrap.
 */
public final class ForgeHands extends DropSwapAbility<ForgeHands.Config> {
  static final Id ANCIENT_DEBRIS = Id.minecraft("ancient_debris");
  static final Id NETHERITE_SCRAP = Id.minecraft("netherite_scrap");

  public ForgeHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
  }

  @Override
  protected boolean applies(PlayerRef player, Id broken, int level) {
    return NetherKit.burning(player) && (PickaxeAutosmelt.getIngotFor(broken) != null
        || (ANCIENT_DEBRIS.equals(broken) && level >= getConfig().debrisFromLevel));
  }

  @Override
  protected @Nullable Id swap(Id broken, Id drop, int level) {
    if (ANCIENT_DEBRIS.equals(broken)) {
      return ANCIENT_DEBRIS.equals(drop) && level >= getConfig().debrisFromLevel ? NETHERITE_SCRAP : null;
    }
    Id raw = PickaxeAutosmelt.getRawDropFor(broken);
    return raw != null && raw.equals(drop) ? PickaxeAutosmelt.getIngotFor(broken) : null;
  }

  @Override
  protected int look() {
    return 3;
  }

  @Override
  protected double chance(int level) {
    return byLevel(getConfig().smeltedByLevel, level);
  }

  @ConfigDescription("While you burn, ore you mine comes out smelted.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of raw ore drops smelted while you burn, at levels 1, 2 and 3.", impact = "Higher values smelt more of what you mine.")
    double[] smeltedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "First level at which ancient debris comes out as netherite scrap.", impact = "Lower values give scrap sooner; 4 or more turns it off.")
    int debrisFromLevel = 3;
  }
}
