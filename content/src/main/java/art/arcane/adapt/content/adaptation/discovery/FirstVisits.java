package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Trailblazer's record of the biomes and structure types a player has been to, and the structures around a spot. */
public final class FirstVisits {
  private static final String BIOME_COUNT = "discovery.trailblazer.biomes";
  private static final Map<Id, BiConsumer<PlayerRef, GeneratedStructure>> VISITS = new ConcurrentHashMap<>();

  private FirstVisits() {
  }

  public enum Visit {
    NONE,
    BIOME,
    STRUCTURE
  }

  /** Records where the player stands and says whether it is a biome or structure type they had never visited. */
  public static Visit record(PlayerProfile data, PlayerRef player) {
    return record(data, player, structuresAround(player.location()));
  }

  /** As {@link #record(PlayerProfile, PlayerRef)}, with the structures around the player already read. */
  public static Visit record(PlayerProfile data, PlayerRef player, List<GeneratedStructure> around) {
    Loc loc = player.location();
    WorldRef world = loc.world();
    if (world == null) {
      return Visit.NONE;
    }
    Id biome = world.blockAt(loc).biome();
    String biomeKey = biomeKey(biome);
    if (data.stat(biomeKey) <= 0) {
      data.addStat(biomeKey, 1);
      data.addStat(BIOME_COUNT, 1);
      return Visit.BIOME;
    }

    for (GeneratedStructure structure : around) {
      if (logged(data, structure.structure())) {
        continue;
      }
      data.addStat(structureKey(structure.structure()), 1);
      for (BiConsumer<PlayerRef, GeneratedStructure> listener : VISITS.values()) {
        listener.accept(player, structure);
      }
      return Visit.STRUCTURE;
    }
    return Visit.NONE;
  }

  /**
   * Calls {@code listener} on each first visit to a structure type; registering again under {@code key} replaces the
   * earlier listener.
   */
  public static Subscription onVisit(Id key, BiConsumer<PlayerRef, GeneratedStructure> listener) {
    VISITS.put(key, listener);
    return () -> VISITS.remove(key, listener);
  }

  /** Whether the player has been to a structure of this type. */
  public static boolean logged(PlayerProfile data, Id structure) {
    return data.stat(structureKey(structure)) > 0;
  }

  /** Whether the player has stood in this biome. */
  public static boolean biomeLogged(PlayerProfile data, Id biome) {
    return data.stat(biomeKey(biome)) > 0;
  }

  /** The number of biomes the player has stood in since the count was kept. */
  public static int biomeCount(PlayerProfile data) {
    return (int) data.stat(BIOME_COUNT);
  }

  private static String biomeKey(Id biome) {
    return "discovery.trailblazer.biome." + biome;
  }

  private static String structureKey(Id structure) {
    return "discovery.trailblazer.structure." + structure;
  }

  /** The structures whose bounds hold {@code loc}, from the pieces reaching into its chunk. Owning thread of the chunk. */
  public static List<GeneratedStructure> structuresAround(Loc loc) {
    WorldRef world = loc.world();
    if (world == null) {
      return List.of();
    }
    List<GeneratedStructure> around = new ArrayList<>(1);
    for (GeneratedStructure structure : world.structuresAt(loc.chunkX(), loc.chunkZ())) {
      if (DiscoveryStructures.contains(structure.bounds(), loc.x(), loc.y(), loc.z())) {
        around.add(structure);
      }
    }
    return around;
  }

  /**
   * The smallest structure box holding {@code loc}, from loaded chunks only. Platforms report only whole structure
   * bounds today, so this is the tightest structure, not a single piece. Owning thread of the chunk.
   */
  public static @Nullable Box pieceAround(Loc loc) {
    Box smallest = null;
    double smallestVolume = Double.MAX_VALUE;
    for (GeneratedStructure structure : structuresAround(loc)) {
      Box box = structure.bounds();
      double volume = (box.maxX() - box.minX()) * (box.maxY() - box.minY()) * (box.maxZ() - box.minZ());
      if (volume < smallestVolume) {
        smallest = box;
        smallestVolume = volume;
      }
    }
    return smallest;
  }
}
