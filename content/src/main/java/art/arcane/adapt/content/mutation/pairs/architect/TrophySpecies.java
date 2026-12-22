package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Which species a framed item stands for. A head names its mob; a signature drop names the mob it comes from. Species
 * with close kin (strays, husks, cave spiders) count as one species. Bosses never appear here.
 */
final class TrophySpecies {
  /** A species and whether the item that names it is its head. */
  record Kind(Id species, boolean head) {
  }

  private static final Map<Id, Id> HEADS = Map.of(
      Id.minecraft("skeleton_skull"), Id.minecraft("skeleton"),
      Id.minecraft("wither_skeleton_skull"), Id.minecraft("wither_skeleton"),
      Id.minecraft("zombie_head"), Id.minecraft("zombie"),
      Id.minecraft("creeper_head"), Id.minecraft("creeper"),
      Id.minecraft("piglin_head"), Id.minecraft("piglin"));

  private static final Map<Id, Id> DROPS = Map.ofEntries(
      Map.entry(Id.minecraft("bone"), Id.minecraft("skeleton")),
      Map.entry(Id.minecraft("rotten_flesh"), Id.minecraft("zombie")),
      Map.entry(Id.minecraft("gunpowder"), Id.minecraft("creeper")),
      Map.entry(Id.minecraft("spider_eye"), Id.minecraft("spider")),
      Map.entry(Id.minecraft("string"), Id.minecraft("spider")),
      Map.entry(Id.minecraft("ender_pearl"), Id.minecraft("enderman")),
      Map.entry(Id.minecraft("blaze_rod"), Id.minecraft("blaze")),
      Map.entry(Id.minecraft("phantom_membrane"), Id.minecraft("phantom")),
      Map.entry(Id.minecraft("slime_ball"), Id.minecraft("slime")),
      Map.entry(Id.minecraft("magma_cream"), Id.minecraft("magma_cube")),
      Map.entry(Id.minecraft("ghast_tear"), Id.minecraft("ghast")),
      Map.entry(Id.minecraft("prismarine_shard"), Id.minecraft("guardian")),
      Map.entry(Id.minecraft("shulker_shell"), Id.minecraft("shulker")),
      Map.entry(Id.minecraft("gold_nugget"), Id.minecraft("zombified_piglin")),
      Map.entry(Id.minecraft("trident"), Id.minecraft("drowned")),
      Map.entry(Id.minecraft("breeze_rod"), Id.minecraft("breeze")),
      Map.entry(Id.minecraft("totem_of_undying"), Id.minecraft("evoker")));

  private static final Map<Id, Id> KIN = Map.of(
      Id.minecraft("stray"), Id.minecraft("skeleton"),
      Id.minecraft("bogged"), Id.minecraft("skeleton"),
      Id.minecraft("husk"), Id.minecraft("zombie"),
      Id.minecraft("zombie_villager"), Id.minecraft("zombie"),
      Id.minecraft("cave_spider"), Id.minecraft("spider"));

  private TrophySpecies() {
  }

  /** What {@code item} stands for, or null when it names no species. */
  static @Nullable Kind of(Id item) {
    Id head = HEADS.get(item);
    if (head != null) {
      return new Kind(head, true);
    }
    Id drop = DROPS.get(item);
    return drop == null ? null : new Kind(drop, false);
  }

  /** The species a mob of {@code type} counts as. */
  static Id speciesOf(Id type) {
    return KIN.getOrDefault(type, type);
  }
}
