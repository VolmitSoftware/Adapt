package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Nether leading Architect, first ability: Nether stone mined in the Nether can drop dressed, one for one: netherrack
 * as nether bricks, basalt as polished basalt, blackstone as polished blackstone bricks.
 */
public final class BrickfiredQuarry extends DropSwapAbility<BrickfiredQuarry.Config> {
  private static final Map<Id, Id> DRESSED = Map.of(
      Id.minecraft("netherrack"), Id.minecraft("nether_bricks"),
      Id.minecraft("basalt"), Id.minecraft("polished_basalt"),
      Id.minecraft("blackstone"), Id.minecraft("polished_blackstone_bricks"));

  public BrickfiredQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
  }

  @Override
  protected boolean applies(PlayerRef player, Id broken, int level) {
    return DRESSED.containsKey(broken) && NetherKit.inNether(player);
  }

  @Override
  protected @Nullable Id swap(Id broken, Id drop, int level) {
    return broken.equals(drop) ? DRESSED.get(drop) : null;
  }

  @Override
  protected int look() {
    return 0;
  }

  @Override
  protected double chance(int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  @ConfigDescription("Nether stone you mine in the Nether can drop as dressed building blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of matching drops that come out dressed, at levels 1, 2 and 3.", impact = "Higher values dress more of what you mine.")
    double[] chanceByLevel = {0.4D, 0.7D, 1D};
  }
}
