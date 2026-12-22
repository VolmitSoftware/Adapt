package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Grass, ferns, crops, flowers, bushes, saplings and leaves a player can hide in. */
final class PlantCover {
  private static final Id FLOWERS = Id.minecraft("flowers");
  private static final Id CROPS = Id.minecraft("crops");
  private static final Set<String> PLANTS = Set.of("short_grass", "grass", "tall_grass", "fern", "large_fern",
      "wheat", "carrots", "potatoes", "beetroots", "sweet_berry_bush", "dead_bush", "sugar_cane", "bamboo",
      "pitcher_plant", "pitcher_crop", "torchflower_crop", "melon_stem", "pumpkin_stem", "nether_wart",
      "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip",
      "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "torchflower", "sunflower", "lilac",
      "rose_bush", "peony", "wither_rose", "pink_petals", "bush", "firefly_bush", "short_dry_grass", "tall_dry_grass",
      "azalea", "flowering_azalea", "mangrove_propagule");

  private PlantCover() {
  }

  /** Whether the block the entity stands in, or the one above it, is a plant. */
  static boolean covered(EntityRef entity) {
    BlockRef feet = entity.world().blockAt(entity.location());
    return plant(feet.type()) || plant(feet.relative(0, 1, 0).type());
  }

  static boolean plant(Id type) {
    if (type == null || type.path() == null) {
      return false;
    }
    if (type.isMinecraft() && (PLANTS.contains(type.path()) || leaves(type) || type.path().endsWith("_sapling"))) {
      return true;
    }
    return AdaptApi.platform().host().registries().isTagged(RegistryKind.BLOCK, FLOWERS, type)
        || AdaptApi.platform().host().registries().isTagged(RegistryKind.BLOCK, CROPS, type);
  }

  /** Whether the block is a leaf block: solid to walk into, but still cover. */
  static boolean leaves(Id type) {
    return type != null && type.isMinecraft() && type.path() != null && type.path().endsWith("_leaves");
  }
}
