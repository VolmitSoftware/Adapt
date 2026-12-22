package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Field Pavise's planted pavises in loaded chunks: each one's owner, the six cells it stands in and the durability it
 * has left. A pavise is kept in the chunk data of its anchor cell, read lazily the first time anything near it asks.
 */
final class Pavises {
  private final Map<Spot, Pavise> byCell = new ConcurrentHashMap<>();
  private final Map<UUID, Pavise> byId = new ConcurrentHashMap<>();
  private final Set<Long> scanned = ConcurrentHashMap.newKeySet();

  /** One planted pavise; {@code fx, fz} is the way its face looks. */
  static final class Pavise {
    final UUID id;
    final UUID owner;
    final UUID world;
    final List<BlockPos> cells;
    final int max;
    final int fx;
    final int fz;
    volatile int left;

    Pavise(UUID id, UUID owner, UUID world, List<BlockPos> cells, int left, int max, int fx, int fz) {
      this.id = id;
      this.owner = owner;
      this.world = world;
      this.cells = List.copyOf(cells);
      this.left = left;
      this.max = max;
      this.fx = fx;
      this.fz = fz;
    }

    BlockPos anchor() {
      return cells.get(0);
    }

    String encode() {
      StringBuilder text = new StringBuilder();
      text.append(id).append(';').append(owner).append(';').append(left).append(';').append(max).append(';')
          .append(fx).append(';').append(fz).append(';');
      for (int i = 0; i < cells.size(); i++) {
        BlockPos cell = cells.get(i);
        text.append(i == 0 ? "" : "|").append(cell.x()).append(',').append(cell.y()).append(',').append(cell.z());
      }
      return text.toString();
    }

    static @Nullable Pavise decode(UUID world, String text) {
      String[] parts = text.split(";");
      if (parts.length != 7) {
        return null;
      }
      try {
        List<BlockPos> cells = new ArrayList<>();
        for (String cell : parts[6].split("\\|")) {
          String[] xyz = cell.split(",");
          cells.add(new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2])));
        }
        return cells.isEmpty() ? null : new Pavise(UUID.fromString(parts[0]), UUID.fromString(parts[1]), world, cells,
            Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), Integer.parseInt(parts[5]));
      } catch (IllegalArgumentException bad) {
        return null;
      }
    }
  }

  record Spot(UUID world, int x, int y, int z) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }
  }

  static long chunkKey(UUID world, int chunkX, int chunkZ) {
    return world.hashCode() * 31L + ChunkPos.key(chunkX, chunkZ);
  }

  boolean scanned(UUID world, int chunkX, int chunkZ) {
    return scanned.contains(chunkKey(world, chunkX, chunkZ));
  }

  void markScanned(UUID world, int chunkX, int chunkZ) {
    scanned.add(chunkKey(world, chunkX, chunkZ));
  }

  /** Forgets the chunk and every pavise anchored in it. */
  void unload(WorldRef world, int chunkX, int chunkZ) {
    scanned.remove(chunkKey(world.uid(), chunkX, chunkZ));
    for (Pavise pavise : List.copyOf(byId.values())) {
      if (pavise.world.equals(world.uid()) && (pavise.anchor().x() >> 4) == chunkX && (pavise.anchor().z() >> 4) == chunkZ) {
        forget(pavise);
      }
    }
  }

  void add(Pavise pavise) {
    byId.put(pavise.id, pavise);
    for (BlockPos cell : pavise.cells) {
      byCell.put(new Spot(pavise.world, cell.x(), cell.y(), cell.z()), pavise);
    }
  }

  void forget(Pavise pavise) {
    byId.remove(pavise.id);
    for (BlockPos cell : pavise.cells) {
      byCell.remove(new Spot(pavise.world, cell.x(), cell.y(), cell.z()), pavise);
    }
  }

  @Nullable Pavise at(BlockRef block) {
    return byCell.get(Spot.of(block));
  }

  @Nullable Pavise byId(UUID id) {
    return byId.get(id);
  }

  boolean empty() {
    return byId.isEmpty();
  }

  /** The pavises anchored in a chunk, for writing back to its data. */
  List<String> anchoredIn(UUID world, int chunkX, int chunkZ) {
    List<String> lines = new ArrayList<>();
    for (Pavise pavise : byId.values()) {
      if (pavise.world.equals(world) && (pavise.anchor().x() >> 4) == chunkX && (pavise.anchor().z() >> 4) == chunkZ) {
        lines.add(pavise.encode());
      }
    }
    return lines;
  }

  boolean ownsAny(UUID owner) {
    for (Pavise pavise : byId.values()) {
      if (pavise.owner.equals(owner)) {
        return true;
      }
    }
    return false;
  }

  void clear() {
    byCell.clear();
    byId.clear();
    scanned.clear();
  }
}
