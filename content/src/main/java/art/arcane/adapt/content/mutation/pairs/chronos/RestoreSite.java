package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Restore Point's mark: a cube of block states taken at one moment, kept as a palette with one index per cell, and the
 * positions inside it the owner placed since, each with the block type they placed there.
 */
final class RestoreSite {
  static final int UNKNOWN = -1;
  private static final int HEADER = 8;

  final UUID world;
  final int minX;
  final int minY;
  final int minZ;
  final int size;
  final long takenAt;
  final long expiresAt;
  final List<String> palette;
  final int[] cells;
  final LinkedHashMap<Long, Long> placed = new LinkedHashMap<>();
  private final Map<String, Integer> indexes = new HashMap<>();
  int captured;

  RestoreSite(UUID world, int minX, int minY, int minZ, int size, long takenAt, long expiresAt) {
    this.world = world;
    this.minX = minX;
    this.minY = minY;
    this.minZ = minZ;
    this.size = size;
    this.takenAt = takenAt;
    this.expiresAt = expiresAt;
    this.palette = new ArrayList<>();
    this.cells = new int[size * size * size];
    Arrays.fill(cells, UNKNOWN);
  }

  boolean done() {
    return captured >= cells.length;
  }

  boolean live(long now) {
    return now < expiresAt;
  }

  boolean contains(WorldRef in, int x, int y, int z) {
    return world.equals(in.uid()) && x >= minX && x < minX + size && y >= minY && y < minY + size && z >= minZ
        && z < minZ + size;
  }

  boolean contains(BlockRef block) {
    return contains(block.world(), block.x(), block.y(), block.z());
  }

  int index(int x, int y, int z) {
    return (((y - minY) * size) + (z - minZ)) * size + (x - minX);
  }

  BlockPos pos(int index) {
    int x = index % size;
    int z = (index / size) % size;
    int y = index / (size * size);
    return new BlockPos(minX + x, minY + y, minZ + z);
  }

  /**
   * Reads up to {@code budget} more cells from the world; a cell outside this thread's region, or a lent or held one,
   * stays unknown so it is never rebuilt.
   */
  void capture(WorldRef in, int budget) {
    int end = Math.min(cells.length, captured + Math.max(1, budget));
    for (; captured < end; captured++) {
      BlockPos pos = pos(captured);
      if (in.isChunkLoaded(pos.x() >> 4, pos.z() >> 4) && AdaptApi.scheduler().owns(in, pos.x() >> 4, pos.z() >> 4)) {
        BlockRef block = in.blockAt(pos.x(), pos.y(), pos.z());
        if (!TemporaryBlocks.isHeld(block)) {
          cells[captured] = paletteIndex(block.state().asString());
        }
      }
    }
  }

  private int paletteIndex(String state) {
    Integer known = indexes.get(state);
    if (known != null) {
      return known;
    }
    palette.add(state);
    indexes.put(state, palette.size() - 1);
    return palette.size() - 1;
  }

  /** The state the cell had when the mark was taken; null when unknown. */
  @Nullable String stateAt(int index) {
    int entry = cells[index];
    return entry < 0 || entry >= palette.size() ? null : palette.get(entry);
  }

  void record(BlockRef block, int cap) {
    placed.remove(block.pos().asLong());
    placed.put(block.pos().asLong(), typeHash(block.type()));
    Iterator<Long> oldest = placed.keySet().iterator();
    while (placed.size() > cap && oldest.hasNext()) {
      oldest.next();
      oldest.remove();
    }
  }

  boolean forget(BlockRef block) {
    return placed.remove(block.pos().asLong()) != null;
  }

  static long typeHash(Id type) {
    return type.toString().hashCode();
  }

  long[] header() {
    return new long[]{world.getMostSignificantBits(), world.getLeastSignificantBits(), minX, minY, minZ, size, takenAt,
        expiresAt};
  }

  /** The cells as runs of {@code (palette index, length)} pairs. */
  int[] runs() {
    List<Integer> runs = new ArrayList<>();
    int at = 0;
    while (at < cells.length) {
      int value = cells[at];
      int length = 1;
      while (at + length < cells.length && cells[at + length] == value) {
        length++;
      }
      runs.add(value);
      runs.add(length);
      at += length;
    }
    int[] packed = new int[runs.size()];
    for (int i = 0; i < packed.length; i++) {
      packed[i] = runs.get(i);
    }
    return packed;
  }

  long[] placedArray() {
    long[] packed = new long[placed.size() * 2];
    int i = 0;
    for (Map.Entry<Long, Long> entry : placed.entrySet()) {
      packed[i++] = entry.getKey();
      packed[i++] = entry.getValue();
    }
    return packed;
  }

  /** A site written by {@link #header}, {@link #runs} and {@link #placedArray}; null when the parts do not fit. */
  static @Nullable RestoreSite read(@Nullable long[] header, @Nullable List<String> palette, @Nullable int[] runs,
                                    @Nullable long[] placed) {
    if (header == null || header.length != HEADER || palette == null || runs == null || header[5] <= 0) {
      return null;
    }
    RestoreSite site = new RestoreSite(new UUID(header[0], header[1]), (int) header[2], (int) header[3],
        (int) header[4], (int) header[5], header[6], header[7]);
    site.palette.addAll(palette);
    int at = 0;
    for (int i = 0; i + 1 < runs.length; i += 2) {
      int length = Math.max(0, Math.min(runs[i + 1], site.cells.length - at));
      Arrays.fill(site.cells, at, at + length, runs[i]);
      at += length;
    }
    if (at != site.cells.length) {
      return null;
    }
    site.captured = site.cells.length;
    if (placed != null) {
      for (int i = 0; i + 1 < placed.length; i += 2) {
        site.placed.put(placed[i], placed[i + 1]);
      }
    }
    return site;
  }

  /** The state {@code text} names, in the vanilla string form {@link BlockStateRef#asString} writes. */
  static @Nullable BlockStateRef decode(String text) {
    int open = text.indexOf('[');
    Id type = Id.tryParse(open < 0 ? text : text.substring(0, open));
    if (type == null) {
      return null;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    if (state == null || open < 0 || !text.endsWith("]")) {
      return state;
    }
    for (String property : text.substring(open + 1, text.length() - 1).split(",")) {
      int equals = property.indexOf('=');
      if (equals <= 0) {
        continue;
      }
      try {
        state = state.with(property.substring(0, equals), property.substring(equals + 1));
      } catch (IllegalArgumentException unknown) {
        AdaptApi.log().verbose("Restore Point skipped an unknown block property " + property);
      }
    }
    return state;
  }
}
