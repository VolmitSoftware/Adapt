package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * One Mason's Watch site: the box its owner marked, the mason golem that keeps it, and the recorded plan of every block
 * the owner placed in it. Saved as JSON in the chunk holding the box's low corner; each cell is packed as palette index
 * and its offset from that corner, so the low bits sort the plan bottom layer first.
 */
final class MasonSite {
  private static final int AXIS_BITS = 6;
  private static final int AXIS_MASK = (1 << AXIS_BITS) - 1;
  private static final int PALETTE_SHIFT = AXIS_BITS * 3;
  private static final String TYPE = "#block";

  String id;
  String owner;
  String golem;
  String world;
  int minX;
  int minY;
  int minZ;
  int maxX;
  int maxY;
  int maxZ;
  List<Map<String, String>> palette = new ArrayList<>();
  int[] cells = new int[0];

  private transient Map<Integer, BlockStateRef> plan;
  private transient TreeSet<Integer> queue;
  private transient boolean dirty;

  /** The largest side a site may have; offsets must fit the packed cell. */
  static int maxSide() {
    return AXIS_MASK + 1;
  }

  static MasonSite record(UUID owner, UUID golem, WorldRef world, int ax, int ay, int az, int bx, int by, int bz,
                          List<ArchitectPattern.Placement> placements) {
    MasonSite site = new MasonSite();
    site.id = UUID.randomUUID().toString();
    site.owner = owner.toString();
    site.golem = golem.toString();
    site.world = world.uid().toString();
    site.minX = Math.min(ax, bx);
    site.minY = Math.min(ay, by);
    site.minZ = Math.min(az, bz);
    site.maxX = Math.max(ax, bx);
    site.maxY = Math.max(ay, by);
    site.maxZ = Math.max(az, bz);
    site.plan = new HashMap<>();
    site.queue = new TreeSet<>();
    for (ArchitectPattern.Placement placement : placements) {
      BlockRef block = placement.block();
      site.put(block.x(), block.y(), block.z(), placement.state());
    }
    site.dirty = true;
    return site;
  }

  /** Reads the plan back after the site was loaded from JSON; false when it is unusable. */
  boolean decode() {
    if (id == null || owner == null || golem == null || world == null || palette == null || cells == null) {
      return false;
    }
    List<BlockStateRef> states = new ArrayList<>(palette.size());
    for (Map<String, String> entry : palette) {
      states.add(state(entry));
    }
    plan = new HashMap<>();
    queue = new TreeSet<>();
    for (int cell : cells) {
      int index = cell >>> PALETTE_SHIFT;
      BlockStateRef state = index < states.size() ? states.get(index) : null;
      if (state != null) {
        plan.put(cell & ((1 << PALETTE_SHIFT) - 1), state);
      }
    }
    return true;
  }

  /** Writes the plan into the JSON fields before a save. */
  void encode() {
    Map<String, Integer> indices = new HashMap<>();
    palette = new ArrayList<>();
    cells = new int[plan.size()];
    int at = 0;
    for (Map.Entry<Integer, BlockStateRef> entry : new TreeMap<>(plan).entrySet()) {
      Map<String, String> described = describe(entry.getValue());
      String key = described.toString();
      Integer index = indices.get(key);
      if (index == null) {
        index = palette.size();
        palette.add(described);
        indices.put(key, index);
      }
      cells[at++] = (index << PALETTE_SHIFT) | entry.getKey();
    }
    dirty = false;
  }

  boolean contains(BlockRef block) {
    return block.world().uid().toString().equals(world) && block.x() >= minX && block.x() <= maxX
        && block.y() >= minY && block.y() <= maxY && block.z() >= minZ && block.z() <= maxZ;
  }

  @Nullable BlockStateRef planned(int x, int y, int z) {
    return plan.get(local(x, y, z));
  }

  void put(int x, int y, int z, BlockStateRef state) {
    plan.put(local(x, y, z), state);
    dirty = true;
  }

  void forget(int x, int y, int z) {
    int local = local(x, y, z);
    if (plan.remove(local) != null) {
      dirty = true;
    }
    queue.remove(local);
  }

  int size() {
    return plan.size();
  }

  boolean dirty() {
    return dirty;
  }

  /** Queues a plan cell to be checked and rebuilt; cells outside the plan are ignored. */
  boolean queue(int x, int y, int z) {
    int local = local(x, y, z);
    return plan.containsKey(local) && queue.add(local);
  }

  boolean queued() {
    return !queue.isEmpty();
  }

  /** Takes the lowest queued cell as a world position, or null when none is queued. */
  int @Nullable [] poll() {
    Integer local = queue.pollFirst();
    if (local == null) {
      return null;
    }
    return new int[]{minX + (local & AXIS_MASK), minY + (local >> (AXIS_BITS * 2)), minZ + ((local >> AXIS_BITS) & AXIS_MASK)};
  }

  /** Puts a cell taken with {@link #poll} back. */
  void requeue(int x, int y, int z) {
    queue.add(local(x, y, z));
  }

  UUID ownerId() {
    return UUID.fromString(owner);
  }

  UUID golemId() {
    return UUID.fromString(golem);
  }

  UUID worldId() {
    return UUID.fromString(world);
  }

  int cornerChunkX() {
    return minX >> 4;
  }

  int cornerChunkZ() {
    return minZ >> 4;
  }

  private int local(int x, int y, int z) {
    return ((y - minY) << (AXIS_BITS * 2)) | ((z - minZ) << AXIS_BITS) | (x - minX);
  }

  private static Map<String, String> describe(BlockStateRef state) {
    Map<String, String> described = new TreeMap<>(state.properties());
    described.put(TYPE, state.type().toString());
    return described;
  }

  private static @Nullable BlockStateRef state(Map<String, String> entry) {
    Id type = entry == null ? null : Id.tryParse(entry.get(TYPE));
    BlockStateRef state = type == null ? null : AdaptApi.platform().host().items().blockState(type);
    if (state == null) {
      return null;
    }
    for (Map.Entry<String, String> property : entry.entrySet()) {
      if (TYPE.equals(property.getKey())) {
        continue;
      }
      try {
        state = state.with(property.getKey(), property.getValue());
      } catch (IllegalArgumentException unknown) {
        AdaptApi.log().verbose("Mason's Watch skipped an unknown block property " + property.getKey());
      }
    }
    return state;
  }
}
