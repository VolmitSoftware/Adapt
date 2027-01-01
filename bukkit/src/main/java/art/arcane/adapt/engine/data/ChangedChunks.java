package art.arcane.adapt.engine.data;

import art.arcane.volmlib.util.mantle.runtime.MantleChunk;
import art.arcane.volmlib.util.mantle.runtime.TectonicPlate;
import art.arcane.volmlib.util.matter.Matter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The chunks that differ from their region file. A write marks its chunk while it holds the region's pin, so a region
 * sealed for a save has no write under way and every finished one marked.
 */
final class ChangedChunks {
  private static final int REGION_EDGE_CHUNKS = 32;

  private final Set<MantleChunk<Matter>> chunks = ConcurrentHashMap.newKeySet();

  void mark(MantleChunk<Matter> chunk) {
    chunks.add(chunk);
  }

  boolean any(TectonicPlate<Matter> region) {
    for (int x = 0; x < REGION_EDGE_CHUNKS; x++) {
      for (int z = 0; z < REGION_EDGE_CHUNKS; z++) {
        MantleChunk<Matter> chunk = region.get(x, z);
        if (chunk != null && chunks.contains(chunk)) {
          return true;
        }
      }
    }
    return false;
  }

  /** Removes and returns the marks of a sealed region. They go back through {@link #restore} when it is not written. */
  List<MantleChunk<Matter>> take(TectonicPlate<Matter> region) {
    List<MantleChunk<Matter>> taken = new ArrayList<>();
    for (int x = 0; x < REGION_EDGE_CHUNKS; x++) {
      for (int z = 0; z < REGION_EDGE_CHUNKS; z++) {
        MantleChunk<Matter> chunk = region.get(x, z);
        if (chunk != null && chunks.remove(chunk)) {
          taken.add(chunk);
        }
      }
    }
    return taken;
  }

  void restore(Collection<MantleChunk<Matter>> taken) {
    chunks.addAll(taken);
  }
}
