package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

/** Planting and growing the Herbalism pair abilities share. */
final class HerbalismSowing {
  private static final String AGE = "age";

  private HerbalismSowing() {
  }

  /** The first seed in the player's inventory that plants on farmland, else null. */
  static @Nullable Id seed(PlayerRef player) {
    for (ItemRef item : player.inventory().contents()) {
      if (item == null || item.isEmpty() || HerbalismSeedSower.NETHER_WART.equals(item.type())) {
        continue;
      }
      if (HerbalismSeedSower.cropType(item.type()) != null) {
        return item.type();
      }
    }
    return null;
  }

  /** Plants a seed from the player's inventory on empty farmland, using up the seed. */
  static boolean sow(PlayerRef player, BlockRef farmland) {
    BlockRef above = farmland.relative(BlockFace.UP);
    if (!HerbalismSeedSower.FARMLAND.equals(farmland.type()) || !above.isAir()) {
      return false;
    }
    Id seed = seed(player);
    Id crop = seed == null ? null : HerbalismSeedSower.cropType(seed);
    if (crop == null || player.inventory().removeItem(seed, 1) < 1) {
      return false;
    }
    above.setType(crop, true);
    return true;
  }

  /** Ages a growing crop by up to {@code stages}; whether it grew. */
  static boolean grow(BlockRef crop, int stages) {
    BlockStateRef state = crop.state();
    int max = state.maxAge();
    int age = state.age();
    if (max <= 0 || age >= max) {
      return false;
    }
    crop.setState(state.with(AGE, Integer.toString(Math.min(max, age + stages))), true);
    return true;
  }
}
