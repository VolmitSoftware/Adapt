package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which surfaces each player holds, read by the collision hook on one side. The server and the client keep separate
 * tables because an integrated server shares the JVM and the player UUID with its client.
 */
public final class SurfaceTable {
    public static final SurfaceTable SERVER = new SurfaceTable();
    public static final SurfaceTable CLIENT = new SurfaceTable();

    private final Map<UUID, Map<Id, Grant>> players = new ConcurrentHashMap<>();
    private volatile boolean empty = true;
    private volatile Object boundLevel;

    /** One held surface. Cells are packed with {@link #pack}. */
    public record Grant(Id key, SurfaceSpec.Medium medium, double reach, Set<Long> cells) {
        public List<BlockPos> cellList() {
            List<BlockPos> list = new ArrayList<>(cells.size());
            for (long packed : cells) {
                list.add(unpack(packed));
            }
            return list;
        }
    }

    public boolean isEmpty() {
        return empty;
    }

    /** Replaces the surface the player holds under the key. */
    public Grant put(UUID player, Id key, SurfaceSpec.Medium medium, double reach, Collection<BlockPos> cells) {
        Set<Long> packed = ConcurrentHashMap.newKeySet();
        for (BlockPos cell : cells) {
            packed.add(pack(cell.x(), cell.y(), cell.z()));
        }
        Grant grant = new Grant(key, medium, reach, packed);
        players.computeIfAbsent(player, (UUID ignored) -> new ConcurrentHashMap<>()).put(key, grant);
        empty = false;
        return grant;
    }

    public Grant get(UUID player, Id key) {
        Map<Id, Grant> held = players.get(player);
        return held == null ? null : held.get(key);
    }

    public Collection<Grant> held(UUID player) {
        Map<Id, Grant> held = players.get(player);
        return held == null ? List.of() : List.copyOf(held.values());
    }

    public boolean addCell(UUID player, Id key, BlockPos cell) {
        Grant grant = get(player, key);
        return grant != null && grant.cells.add(pack(cell.x(), cell.y(), cell.z()));
    }

    public boolean removeCell(UUID player, Id key, BlockPos cell) {
        Grant grant = get(player, key);
        return grant != null && grant.cells.remove(pack(cell.x(), cell.y(), cell.z()));
    }

    public Grant remove(UUID player, Id key) {
        Map<Id, Grant> held = players.get(player);
        if (held == null) {
            return null;
        }
        Grant removed = held.remove(key);
        if (held.isEmpty()) {
            players.remove(player, held);
        }
        refresh();
        return removed;
    }

    public void removeAll(UUID player) {
        players.remove(player);
        refresh();
    }

    public void clear() {
        players.clear();
        boundLevel = null;
        refresh();
    }

    /** Ties the table to a client level; a lookup from any other level clears it. */
    public void bind(Object level) {
        boundLevel = level;
    }

    /** False, and the table cleared, when the table holds surfaces of a level other than {@code level}. */
    public boolean bound(Object level) {
        Object current = boundLevel;
        if (current == null || current == level) {
            return true;
        }
        clear();
        return false;
    }

    /**
     * Whether the top of the fluid cell at x, y, z is solid for the player standing at px, pz. A water or powder snow
     * surface gives way while the player sneaks; a lava surface does not.
     */
    public boolean fluidSolid(UUID player, SurfaceSpec.Medium medium, int x, int y, int z, double px, double pz,
                              boolean descending) {
        if (empty || medium == SurfaceSpec.Medium.CELLS) {
            return false;
        }
        if (descending && medium != SurfaceSpec.Medium.LAVA) {
            return false;
        }
        Map<Id, Grant> held = players.get(player);
        if (held == null) {
            return false;
        }
        for (Grant grant : held.values()) {
            if (grant.medium == medium && withinReach(grant.reach, x, z, px, pz)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the cell was added to any surface the player holds. */
    public boolean cellSolid(UUID player, int x, int y, int z) {
        if (empty) {
            return false;
        }
        Map<Id, Grant> held = players.get(player);
        if (held == null) {
            return false;
        }
        long packed = pack(x, y, z);
        for (Grant grant : held.values()) {
            if (!grant.cells.isEmpty() && grant.cells.contains(packed)) {
                return true;
            }
        }
        return false;
    }

    static boolean withinReach(double reach, int x, int z, double px, double pz) {
        if (reach <= 0.0D) {
            return true;
        }
        double dx = x + 0.5D - px;
        double dz = z + 0.5D - pz;
        return dx * dx + dz * dz <= reach * reach;
    }

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static BlockPos unpack(long packed) {
        int x = (int) (packed >> 38);
        int y = (int) (packed << 52 >> 52);
        int z = (int) (packed << 26 >> 38);
        return new BlockPos(x, y, z);
    }

    private void refresh() {
        empty = players.isEmpty();
    }
}
