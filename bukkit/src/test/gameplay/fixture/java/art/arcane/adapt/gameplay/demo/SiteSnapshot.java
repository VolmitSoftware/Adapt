package art.arcane.adapt.gameplay.demo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * The pristine state of one site on this stage, captured on its first visit: block data of every cell in V as a palette
 * index array, tile entity copies, the baseline entities in S, and digests of V and of the ring R.
 */
final class SiteSnapshot {
    static final String DIGEST_VERSION = "adapt-site-digest/1";
    static final String RING_VERSION = "adapt-site-ring/1";
    static final int DIRTY_EVERY = 10;

    private final DemoSite site;
    private final World world;
    private final DemoSite.Box volume;
    private final DemoSite.Box box;
    private final DemoSite.Box ringOuter;
    private final DemoSite.Box sweep;
    private final List<BlockData> palette;
    private final int[] cells;
    private final List<BlockState> tiles;
    private final List<Baseline> baseline;
    private final String digest;
    private final String ringDigest;
    private int restores;

    private SiteSnapshot(DemoSite site, World world, List<BlockData> palette, int[] cells, List<BlockState> tiles, List<Baseline> baseline) {
        this.site = site;
        this.world = world;
        this.volume = absoluteVolume(site, world);
        this.box = clamp(site.box().shift(site.anchor()), world);
        this.ringOuter = clamp(site.ringBounds().shift(site.anchor()), world);
        this.sweep = clamp(site.sweepVolume().shift(site.anchor()), world);
        this.palette = palette;
        this.cells = cells;
        this.tiles = tiles;
        this.baseline = baseline;
        this.digest = hash(header(DIGEST_VERSION, site, volume), palette, cells);
        this.ringDigest = ringDigest(world, site);
    }

    /** One baseline entity; its id changes when a dead one is respawned from its snapshot. */
    static final class Baseline {
        private UUID id;
        private final EntitySnapshot snapshot;
        private final Location location;

        Baseline(UUID id, EntitySnapshot snapshot, Location location) {
            this.id = id;
            this.snapshot = snapshot;
            this.location = location;
        }

        UUID id() {
            return id;
        }
    }

    /** What a restore did; dirty is null when the site is clean or was not checked. */
    record Restore(int blocks, String dirty) {
    }

    static SiteSnapshot capture(World world, DemoSite site) {
        DemoSite.Box volume = absoluteVolume(site, world);
        BlockData[] live = read(world, volume);
        List<BlockData> palette = new ArrayList<>();
        Map<BlockData, Integer> index = new HashMap<>();
        int[] cells = new int[live.length];
        for (int cell = 0; cell < live.length; cell++) {
            Integer entry = index.get(live[cell]);
            if (entry == null) {
                entry = palette.size();
                palette.add(live[cell]);
                index.put(live[cell], entry);
            }
            cells[cell] = entry;
        }
        return new SiteSnapshot(site, world, List.copyOf(palette), cells, tiles(world, volume), baseline(world, site));
    }

    DemoSite site() {
        return site;
    }

    World world() {
        return world;
    }

    String digest() {
        return digest;
    }

    DemoSite.Box volume() {
        return volume;
    }

    DemoSite.Box ringOuter() {
        return ringOuter;
    }

    int baselineCount() {
        return baseline.size();
    }

    Set<UUID> baselineIds() {
        Set<UUID> ids = new HashSet<>();
        for (Baseline entity : baseline) {
            ids.add(entity.id());
        }
        return ids;
    }

    BoundingBox sweepBounds() {
        return bounds(sweep);
    }

    BoundingBox volumeBounds() {
        return bounds(volume);
    }

    /** Entities, then blocks; dirty is "entities" when a baseline entity could not be respawned. */
    Restore restore() {
        String dirty = restoreEntities();
        int blocks = restoreBlocks();
        restores++;
        return new Restore(blocks, dirty);
    }

    /** True on every 10th restore of this site on this stage. */
    boolean checkDue() {
        return restores > 0 && restores % DIRTY_EVERY == 0;
    }

    /**
     * "volume" or "ring" when the live site differs from what it should be after a restore, else null; {@code expected}
     * is the template digest of V, or this snapshot's own when there is no template.
     */
    String dirtyReason(String expected) {
        if (!liveDigest(world, site).equals(expected)) {
            return "volume";
        }
        if (!ringDigest(world, site).equals(ringDigest)) {
            return "ring";
        }
        return null;
    }

    /** Removes every non-baseline, non-player entity in S, except those in {@code keep}. */
    int sweep(Set<UUID> keep) {
        Set<UUID> ids = baselineIds();
        int removed = 0;
        for (Entity entity : world.getNearbyEntities(sweepBounds())) {
            if (!(entity instanceof Player) && !ids.contains(entity.getUniqueId()) && !keep.contains(entity.getUniqueId())) {
                entity.remove();
                removed++;
            }
        }
        return removed;
    }

    private String restoreEntities() {
        sweep(Set.of());
        String dirty = null;
        for (Baseline entity : baseline) {
            Entity live = Bukkit.getEntity(entity.id);
            if (live == null || live.isDead() || !live.isValid()) {
                if (live != null) {
                    live.remove();
                }
                Entity spawned = entity.snapshot == null ? null : entity.snapshot.createEntity(entity.location);
                if (spawned == null) {
                    dirty = "entities";
                    continue;
                }
                entity.id = spawned.getUniqueId();
                continue;
            }
            if (!(live instanceof Hanging)) {
                BackdropGuard.allowing(() -> live.teleport(entity.location));
                live.setVelocity(new Vector());
            }
            live.setFireTicks(0);
            if (live instanceof LivingEntity living) {
                AttributeInstance max = living.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                if (max != null) {
                    living.setHealth(max.getValue());
                }
            }
        }
        return dirty;
    }

    private int restoreBlocks() {
        BlockData[] live = read(world, volume);
        int[] changed = IntStream.range(0, live.length).parallel().filter(cell -> !live[cell].equals(palette.get(cells[cell]))).toArray();
        int sizeX = volume.sizeX();
        int sizeZ = volume.sizeZ();
        for (int cell : changed) {
            int x = volume.x1() + cell % sizeX;
            int z = volume.z1() + (cell / sizeX) % sizeZ;
            int y = volume.y1() + cell / (sizeX * sizeZ);
            world.getBlockAt(x, y, z).setBlockData(palette.get(cells[cell]), false);
        }
        for (BlockState tile : tiles) {
            tile.update(true, false);
        }
        return changed.length;
    }

    /** Cells inside box, and inside V but outside box, that differ from this snapshot. */
    int[] changedCounts() {
        BlockData[] live = read(world, volume);
        int inside = 0;
        int outside = 0;
        int sizeX = volume.sizeX();
        int sizeZ = volume.sizeZ();
        for (int cell = 0; cell < live.length; cell++) {
            if (live[cell].equals(palette.get(cells[cell]))) {
                continue;
            }
            int x = volume.x1() + cell % sizeX;
            int z = volume.z1() + (cell / sizeX) % sizeZ;
            int y = volume.y1() + cell / (sizeX * sizeZ);
            if (box.contains(x, y, z)) {
                inside++;
            } else {
                outside++;
            }
        }
        return new int[] {inside, outside};
    }

    /** The digest of the live V of a site; chunks must be loadable. */
    static String liveDigest(World world, DemoSite site) {
        DemoSite.Box volume = absoluteVolume(site, world);
        BlockData[] live = read(world, volume);
        MessageDigest digest = sha256();
        digest.update(header(DIGEST_VERSION, site, volume).getBytes(StandardCharsets.UTF_8));
        Map<BlockData, byte[]> lines = new HashMap<>();
        for (BlockData data : live) {
            digest.update(lines.computeIfAbsent(data, SiteSnapshot::line));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static long blockCount(World world, DemoSite site) {
        return absoluteVolume(site, world).volume();
    }

    /** Digest of R: the cells of V grown by 4 that are not in V, in digest order. */
    static String ringDigest(World world, DemoSite site) {
        DemoSite.Box volume = absoluteVolume(site, world);
        DemoSite.Box outer = clamp(site.ringBounds().shift(site.anchor()), world);
        BlockData[] live = read(world, outer);
        MessageDigest digest = sha256();
        digest.update(header(RING_VERSION, site, outer).getBytes(StandardCharsets.UTF_8));
        Map<BlockData, byte[]> lines = new HashMap<>();
        int sizeX = outer.sizeX();
        int sizeZ = outer.sizeZ();
        for (int cell = 0; cell < live.length; cell++) {
            int x = outer.x1() + cell % sizeX;
            int z = outer.z1() + (cell / sizeX) % sizeZ;
            int y = outer.y1() + cell / (sizeX * sizeZ);
            if (!volume.contains(x, y, z)) {
                digest.update(lines.computeIfAbsent(live[cell], SiteSnapshot::line));
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static String header(String version, DemoSite site, DemoSite.Box volume) {
        DemoSite.Cell anchor = site.anchor();
        return version + " " + site.id() + " " + site.world() + " " + anchor.x() + " " + anchor.y() + " " + anchor.z() + " "
                + volume.x1() + " " + volume.y1() + " " + volume.z1() + " " + volume.x2() + " " + volume.y2() + " " + volume.z2() + "\n";
    }

    /** sha256 over the header, then one block data string and a newline per cell in digest order. */
    static String hash(String header, List<?> palette, int[] cells) {
        MessageDigest digest = sha256();
        digest.update(header.getBytes(StandardCharsets.UTF_8));
        byte[][] lines = new byte[palette.size()][];
        for (int entry = 0; entry < lines.length; entry++) {
            Object value = palette.get(entry);
            lines[entry] = ((value instanceof BlockData data ? data.getAsString() : value.toString()) + "\n").getBytes(StandardCharsets.UTF_8);
        }
        for (int cell : cells) {
            digest.update(lines[cell]);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static DemoSite.Box absoluteVolume(DemoSite site, World world) {
        return clamp(site.snapshotVolume().shift(site.anchor()), world);
    }

    static DemoSite.Box clamp(DemoSite.Box box, World world) {
        return box.clampY(world.getMinHeight(), world.getMaxHeight() - 1);
    }

    static BoundingBox bounds(DemoSite.Box box) {
        return new BoundingBox(box.x1(), box.y1(), box.z1(), box.x2() + 1, box.y2() + 1, box.z2() + 1);
    }

    /** Block data of every cell of an absolute box in digest order; chunk snapshots are taken here, read in parallel. */
    static BlockData[] read(World world, DemoSite.Box box) {
        int chunkX1 = box.x1() >> 4;
        int chunkZ1 = box.z1() >> 4;
        int chunksX = (box.x2() >> 4) - chunkX1 + 1;
        int chunksZ = (box.z2() >> 4) - chunkZ1 + 1;
        ChunkSnapshot[] snapshots = new ChunkSnapshot[chunksX * chunksZ];
        for (int cx = 0; cx < chunksX; cx++) {
            for (int cz = 0; cz < chunksZ; cz++) {
                snapshots[cz * chunksX + cx] = world.getChunkAt(chunkX1 + cx, chunkZ1 + cz).getChunkSnapshot(false, false, false);
            }
        }
        BlockData[] cells = new BlockData[Math.toIntExact(box.volume())];
        IntStream.range(0, snapshots.length).parallel().forEach(chunk -> {
            ChunkSnapshot snapshot = snapshots[chunk];
            int baseX = (chunkX1 + chunk % chunksX) << 4;
            int baseZ = (chunkZ1 + chunk / chunksX) << 4;
            int fromX = Math.max(box.x1(), baseX);
            int toX = Math.min(box.x2(), baseX + 15);
            int fromZ = Math.max(box.z1(), baseZ);
            int toZ = Math.min(box.z2(), baseZ + 15);
            for (int y = box.y1(); y <= box.y2(); y++) {
                for (int z = fromZ; z <= toZ; z++) {
                    for (int x = fromX; x <= toX; x++) {
                        cells[box.index(x, y, z)] = snapshot.getBlockData(x & 15, y, z & 15);
                    }
                }
            }
        });
        return cells;
    }

    private static List<BlockState> tiles(World world, DemoSite.Box volume) {
        List<BlockState> tiles = new ArrayList<>();
        for (int cx = volume.x1() >> 4; cx <= volume.x2() >> 4; cx++) {
            for (int cz = volume.z1() >> 4; cz <= volume.z2() >> 4; cz++) {
                tiles.addAll(world.getChunkAt(cx, cz).getTileEntities(block -> volume.contains(block.getX(), block.getY(), block.getZ()), true));
            }
        }
        return tiles;
    }

    private static List<Baseline> baseline(World world, DemoSite site) {
        List<Baseline> entities = new ArrayList<>();
        for (Entity entity : world.getNearbyEntities(bounds(clamp(site.sweepVolume().shift(site.anchor()), world)))) {
            if (!(entity instanceof Player)) {
                entities.add(new Baseline(entity.getUniqueId(), entity.createSnapshot(), entity.getLocation()));
            }
        }
        return entities;
    }

    private static byte[] line(BlockData data) {
        return (data.getAsString() + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
