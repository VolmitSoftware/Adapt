package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Nether leading Axes, second ability: while you burn, logs your axe breaks can drop as charcoal. */
public final class EmberLumber extends DropSwapAbility<EmberLumber.Config> {
  static final Id CHARCOAL = Id.minecraft("charcoal");

  public EmberLumber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("charcoal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
  }

  @Override
  protected boolean applies(PlayerRef player, Id broken, int level) {
    return NetherKit.burning(player) && charrable(broken) && ItemKinds.isAxe(player.inventory().mainHand());
  }

  @Override
  protected @Nullable Id swap(Id broken, Id drop, int level) {
    return charrable(drop) ? CHARCOAL : null;
  }

  @Override
  protected int look() {
    return 2;
  }

  @Override
  protected double chance(int level) {
    return byLevel(getConfig().chanceByLevel, level);
  }

  private static boolean charrable(Id type) {
    return type.path().endsWith("_log") || type.path().endsWith("_wood");
  }

  @ConfigDescription("While you burn, logs your axe breaks can drop as charcoal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each log drop comes out as charcoal, at levels 1, 2 and 3.", impact = "Higher values char more logs.")
    double[] chanceByLevel = {1D / 3D, 2D / 3D, 1D};
  }
}
