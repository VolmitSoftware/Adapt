package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Native Thicket's biome kinds, the plants each raises and where they may stand. */
final class ThicketPlants {
  private static final Set<Id> NATURAL = ids("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt", "mycelium",
      "moss_block", "mud", "sand", "red_sand", "snow_block", "powder_snow", "gravel", "clay", "crimson_nylium",
      "warped_nylium", "soul_soil", "soul_sand", "netherrack");
  private static final Id WATER = Id.minecraft("water");

  private ThicketPlants() {
  }

  /** The kinds of thicket, by the biome they grow in, and the plants they raise. */
  enum Kind {
    THORNS("sweet_berry_bush", "sweet_berry_bush", Id.minecraft("block.sweet_berry_bush.place")),
    CACTUS("cactus", "cactus", Id.minecraft("block.wool.place")),
    VINES("jungle_leaves", "jungle_leaves", Id.minecraft("block.vine.place")),
    DRIPLEAF("big_dripleaf", "big_dripleaf", Id.minecraft("block.big_dripleaf.place")),
    GRASS("azalea", "short_grass", Id.minecraft("block.grass.place")),
    KELP("kelp", "seagrass", Id.minecraft("block.wet_grass.place")),
    ROOTS("crimson_roots", "warped_roots", Id.minecraft("block.roots.place")),
    MUSHROOMS("brown_mushroom", "red_mushroom", Id.minecraft("block.fungus.place"));

    final Id first;
    final Id second;
    final Id sound;

    Kind(String first, String second, Id sound) {
      this.first = Id.minecraft(first);
      this.second = Id.minecraft(second);
      this.sound = sound;
    }
  }

  /** The thicket a biome grows, from its tags where the platform knows them, else its name; null for the End. */
  static @Nullable Kind kind(@Nullable Id biome) {
    if (biome == null) {
      return null;
    }
    Kind tagged = tagged(biome);
    return tagged != null ? tagged : named(biome.path());
  }

  private static @Nullable Kind tagged(Id biome) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    if (registries == null) {
      return null;
    }
    if (tag(registries, biome, "is_ocean") || tag(registries, biome, "is_deep_ocean") || tag(registries, biome, "is_river")) {
      return Kind.KELP;
    }
    if (tag(registries, biome, "is_jungle")) {
      return Kind.VINES;
    }
    if (tag(registries, biome, "is_badlands")) {
      return Kind.CACTUS;
    }
    if (tag(registries, biome, "is_taiga")) {
      return Kind.THORNS;
    }
    return tag(registries, biome, "is_nether") ? Kind.ROOTS : null;
  }

  private static boolean tag(RegistryLookup registries, Id biome, String tag) {
    return registries.isTagged(RegistryKind.BIOME, Id.minecraft(tag), biome);
  }

  static @Nullable Kind named(String biome) {
    if (biome.contains("end") && !biome.contains("endless")) {
      return null;
    }
    if (biome.contains("mushroom") || biome.contains("dark_forest") || biome.contains("pale_garden")) {
      return Kind.MUSHROOMS;
    }
    if (biome.contains("crimson") || biome.contains("warped") || biome.contains("soul_sand") || biome.contains("nether")
        || biome.contains("basalt")) {
      return Kind.ROOTS;
    }
    if (biome.contains("ocean") || biome.contains("river")) {
      return Kind.KELP;
    }
    if (biome.contains("jungle") || biome.contains("swamp") || biome.contains("mangrove")) {
      return Kind.VINES;
    }
    if (biome.contains("desert") || biome.contains("badlands")) {
      return Kind.CACTUS;
    }
    if (biome.contains("lush") || biome.contains("meadow") || biome.contains("cherry")) {
      return Kind.DRIPLEAF;
    }
    if (biome.contains("taiga") || biome.contains("grove")) {
      return Kind.THORNS;
    }
    return Kind.GRASS;
  }

  /** Whether plants may root in this block: natural ground no player placed. */
  static boolean natural(BlockRef ground) {
    return NATURAL.contains(ground.type()) && !XpProvenance.isPlayerPlaced(ground);
  }

  /**
   * The plants of a {@code kind} thicket round {@code center} out to {@code radius}, nearest first, each over natural
   * ground near the center's height: a wall of leaves on the rim for vines, every other column for cactus, water cells
   * for kelp, open air for the rest. The center's own column stays clear.
   */
  static List<TemporaryTerrain.BlockChange> plan(Loc center, Kind kind, int radius, int wallHeight, int snap) {
    WorldRef world = center.world();
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    BlockStateRef first = state(kind, kind.first);
    BlockStateRef second = state(kind, kind.second);
    double outer = radius + 0.5D;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        double distance = Math.sqrt((dx * dx) + (dz * dz));
        if (distance > outer || distance < 1.5D) {
          continue;
        }
        int x = center.blockX() + dx;
        int z = center.blockZ() + dz;
        if (kind == Kind.VINES && distance < radius - 0.5D) {
          continue;
        }
        if (kind == Kind.CACTUS && (Math.floorMod(x, 2) != 0 || Math.floorMod(z, 2) != 0)) {
          continue;
        }
        BlockRef cell = open(world, x, center.blockY(), z, kind == Kind.KELP, snap);
        if (cell == null) {
          continue;
        }
        BlockStateRef plant = Math.floorMod(x + z, 3) == 0 ? second : first;
        int height = kind == Kind.VINES ? wallHeight : 1;
        for (int up = 0; up < height && cell.y() + up < world.maxHeight(); up++) {
          BlockRef stacked = up == 0 ? cell : world.blockAt(x, cell.y() + up, z);
          if (up > 0 && !(stacked.isAir() || (stacked.isReplaceable() && !stacked.isLiquid()))) {
            break;
          }
          changes.add(new TemporaryTerrain.BlockChange(stacked, plant));
        }
      }
    }
    changes.sort(Comparator.comparingDouble((TemporaryTerrain.BlockChange change) ->
        change.block().center().distanceSquared(center)));
    return changes;
  }

  /** The open cell in this column within {@code snap} of {@code y} standing on natural ground; water for kelp. */
  private static @Nullable BlockRef open(WorldRef world, int x, int y, int z, boolean water, int snap) {
    for (int at = y + snap; at >= y - snap; at--) {
      if (at - 1 < world.minHeight() || at >= world.maxHeight()) {
        continue;
      }
      BlockRef cell = world.blockAt(x, at, z);
      boolean fits = water ? WATER.equals(cell.type()) : !cell.isLiquid() && (cell.isAir() || cell.isReplaceable());
      if (!fits) {
        continue;
      }
      BlockRef ground = world.blockAt(x, at - 1, z);
      if (natural(ground)) {
        return cell;
      }
      if (!ground.isAir() && !ground.isLiquid() && !ground.isReplaceable()) {
        return null;
      }
    }
    return null;
  }

  private static BlockStateRef state(Kind kind, Id plant) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(plant);
    return switch (kind) {
      case THORNS -> state.with("age", "2");
      case VINES -> state.with("persistent", "true");
      default -> state;
    };
  }

  private static Set<Id> ids(String... paths) {
    Set<Id> ids = new HashSet<>();
    for (String path : paths) {
      ids.add(Id.minecraft(path));
    }
    return Set.copyOf(ids);
  }
}
