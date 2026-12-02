package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * One player's Glow Miner lights. A sweep reads the sphere around a centre a few hundred blocks per tick; when it
 * finishes, the brightest spots beside exposed ore faces are diffed against the lights already shown. A new sweep
 * starts only after the player moves a block, the range changes or the area is marked dirty.
 */
final class GlowMinerField {
  private static final Id AIR = Id.minecraft("air");
  private static final Id CAVE_AIR = Id.minecraft("cave_air");
  private static final Id WATER = Id.minecraft("water");
  private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
  private static final int FACE_READS = FACES.length + 1;

  /** Reads one block; null when its chunk is not loaded. Each call counts against the tick budget. */
  interface Blocks {
    @Nullable BlockStateRef at(int x, int y, int z);
  }

  /** Sends client-only blocks to the field's player. */
  interface Lights {
    void show(int x, int y, int z, int level, boolean waterlogged);

    void restore(int x, int y, int z);
  }

  private final Map<Long, Integer> shown = new HashMap<>();
  private final Map<Long, Spot> found = new HashMap<>();
  private @Nullable Object world;
  private int centerX;
  private int centerY;
  private int centerZ;
  private int radius = -1;
  private int minY;
  private int maxY;
  private boolean sweeping;
  private boolean dirty;
  private int cursor;
  private int side;
  private long volume;

  /**
   * Asks for lights around a block position. Starts a sweep when none runs and the player moved, the range changed
   * or the field was marked dirty; a running sweep finishes at its old centre first.
   */
  synchronized void request(Object world, int x, int y, int z, int radius, int minY, int maxY) {
    if (this.world != world) {
      forget();
      this.world = world;
    }
    if (sweeping) {
      return;
    }
    if (!dirty && this.radius == radius && centerX == x && centerY == y && centerZ == z) {
      return;
    }
    dirty = false;
    centerX = x;
    centerY = y;
    centerZ = z;
    this.radius = radius;
    this.minY = minY;
    this.maxY = maxY;
    side = (radius * 2) + 1;
    volume = (long) side * side * side;
    cursor = 0;
    found.clear();
    sweeping = true;
  }

  /**
   * Reads at most {@code budget} blocks of the running sweep. When the sweep ends, at most {@code maxLights} spots
   * are lit, brightest and nearest first, and lights no longer wanted are restored. Returns the blocks read.
   */
  synchronized int step(int budget, Blocks blocks, ToIntFunction<Id> brightness, Lights lights, int maxLights) {
    if (!sweeping) {
      return 0;
    }
    int reads = 0;
    long radiusSquared = (long) radius * radius;
    while (cursor < volume) {
      if (budget - reads < FACE_READS) {
        return reads;
      }
      int index = cursor;
      int dx = (index % side) - radius;
      int dz = ((index / side) % side) - radius;
      int dy = (index / (side * side)) - radius;
      cursor++;
      int y = centerY + dy;
      if (y < minY || y >= maxY || ((long) dx * dx) + ((long) dy * dy) + ((long) dz * dz) > radiusSquared) {
        continue;
      }
      int x = centerX + dx;
      int z = centerZ + dz;
      BlockStateRef state = blocks.at(x, y, z);
      reads++;
      if (state == null) {
        continue;
      }
      int level = brightness.applyAsInt(state.type());
      if (level <= 0) {
        continue;
      }
      reads += litFaces(blocks, x, y, z, level);
    }
    sweeping = false;
    apply(lights, maxLights);
    return reads;
  }

  private int litFaces(Blocks blocks, int x, int y, int z, int level) {
    int reads = 0;
    for (int[] face : FACES) {
      int nx = x + face[0];
      int ny = y + face[1];
      int nz = z + face[2];
      if (ny < minY || ny >= maxY) {
        continue;
      }
      BlockStateRef neighbour = blocks.at(nx, ny, nz);
      reads++;
      boolean water = neighbour != null && isWaterSource(neighbour);
      if (neighbour == null || (!water && !isAir(neighbour.type()))) {
        continue;
      }
      long key = pack(nx, ny, nz);
      Spot existing = found.get(key);
      if (existing == null || existing.level() < level) {
        long dx = nx - centerX;
        long dy = ny - centerY;
        long dz = nz - centerZ;
        found.put(key, new Spot(key, level, water, (dx * dx) + (dy * dy) + (dz * dz)));
      }
    }
    return reads;
  }

  private void apply(Lights lights, int maxLights) {
    List<Spot> spots = new ArrayList<>(found.values());
    spots.sort((Spot a, Spot b) -> a.level() != b.level() ? Integer.compare(b.level(), a.level())
        : Long.compare(a.distanceSquared(), b.distanceSquared()));
    Map<Long, Spot> wanted = new HashMap<>();
    for (Spot spot : spots) {
      if (wanted.size() >= maxLights) {
        break;
      }
      wanted.put(spot.key(), spot);
    }
    found.clear();
    Iterator<Map.Entry<Long, Integer>> lit = shown.entrySet().iterator();
    while (lit.hasNext()) {
      Map.Entry<Long, Integer> entry = lit.next();
      if (!wanted.containsKey(entry.getKey())) {
        long key = entry.getKey();
        lights.restore(unpackX(key), unpackY(key), unpackZ(key));
        lit.remove();
      }
    }
    for (Spot spot : wanted.values()) {
      int code = spot.water() ? -spot.level() : spot.level();
      Integer previous = shown.put(spot.key(), code);
      if (previous == null || previous != code) {
        lights.show(unpackX(spot.key()), unpackY(spot.key()), unpackZ(spot.key()), spot.level(), spot.water());
      }
    }
  }

  /** Restores every light shown and stops the sweep. */
  synchronized void clear(Lights lights) {
    for (long key : shown.keySet()) {
      lights.restore(unpackX(key), unpackY(key), unpackZ(key));
    }
    forget();
  }

  /** Drops every light without sending anything, for a client that already lost them. */
  synchronized void forget() {
    shown.clear();
    found.clear();
    sweeping = false;
    dirty = false;
    radius = -1;
    world = null;
  }

  /**
   * Rescans after the current sweep when a block changed within reach of the field. A real block update at a lit spot
   * replaced the client's light, so that spot is no longer counted as shown and the rescan lights it again.
   */
  synchronized void touch(Object world, int x, int y, int z) {
    if (this.world != world || radius < 0) {
      return;
    }
    shown.remove(pack(x, y, z));
    long dx = x - centerX;
    long dy = y - centerY;
    long dz = z - centerZ;
    long reach = radius + 1L;
    if ((dx * dx) + (dy * dy) + (dz * dz) <= reach * reach) {
      dirty = true;
    }
  }

  synchronized int shownCount() {
    return shown.size();
  }

  synchronized boolean sweeping() {
    return sweeping;
  }

  static boolean isAir(Id type) {
    return type.equals(AIR) || type.equals(CAVE_AIR);
  }

  private static boolean isWaterSource(BlockStateRef state) {
    return state.type().equals(WATER) && "0".equals(state.property("level"));
  }

  static long pack(int x, int y, int z) {
    return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFFL);
  }

  static int unpackX(long key) {
    return (int) (key >> 38);
  }

  static int unpackY(long key) {
    return (int) (key << 52 >> 52);
  }

  static int unpackZ(long key) {
    return (int) (key << 26 >> 38);
  }

  private record Spot(long key, int level, boolean water, long distanceSquared) {
  }
}
