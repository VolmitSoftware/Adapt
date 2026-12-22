package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The generated structures stored in the loaded chunks around a point, nearest first and capped per kind. */
final class SurveyReading {
  private SurveyReading() {
  }

  /** One structure start found by a survey: its kind, its whole bounding box and how far the box is from the reader. */
  record Outline(Id kind, Box bounds, double distance) {
  }

  /**
   * Every structure whose box lies within {@code radius} of {@code at}, up to {@code perKindCap} of each kind, read only
   * from chunks that are already loaded.
   */
  static List<Outline> around(WorldRef world, Loc at, int radius, int perKindCap) {
    int chunks = (radius >> 4) + 1;
    Set<String> seen = new HashSet<>();
    Map<Id, List<Outline>> byKind = new HashMap<>();
    for (int cx = at.chunkX() - chunks; cx <= at.chunkX() + chunks; cx++) {
      for (int cz = at.chunkZ() - chunks; cz <= at.chunkZ() + chunks; cz++) {
        if (!world.isChunkLoaded(cx, cz)) {
          continue;
        }
        for (GeneratedStructure structure : world.structuresAt(cx, cz)) {
          if (!seen.add(structure.structure() + "@" + structure.bounds())) {
            continue;
          }
          double distance = distance(structure.bounds(), at);
          if (distance <= radius) {
            byKind.computeIfAbsent(structure.structure(), (Id kind) -> new ArrayList<>())
                .add(new Outline(structure.structure(), structure.bounds(), distance));
          }
        }
      }
    }
    List<Outline> found = new ArrayList<>();
    for (List<Outline> kind : byKind.values()) {
      kind.sort(Comparator.comparingDouble(Outline::distance));
      found.addAll(kind.subList(0, Math.min(perKindCap, kind.size())));
    }
    found.sort(Comparator.comparingDouble(Outline::distance));
    return found;
  }

  /** Blocks from {@code at} to the nearest point of the box; 0 inside it. */
  static double distance(Box box, Loc at) {
    double dx = Math.max(Math.max(box.minX() - at.x(), 0D), at.x() - box.maxX());
    double dy = Math.max(Math.max(box.minY() - at.y(), 0D), at.y() - box.maxY());
    double dz = Math.max(Math.max(box.minZ() - at.z(), 0D), at.z() - box.maxZ());
    return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
  }
}
