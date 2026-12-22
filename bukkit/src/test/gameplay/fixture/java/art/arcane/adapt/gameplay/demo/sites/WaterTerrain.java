package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/** Terrain steps the shore, riverbank and ruins dressers share. Coordinates are anchor-relative. */
final class WaterTerrain {
    /** How far around a trunk its canopy is looked for. */
    private static final int CANOPY_RADIUS = 4;
    private static final int CANOPY_HEIGHT = 18;
    private static final int TRUNK_SCAN_BELOW = 10;
    /** Vanilla leaves decay beyond six steps from a log. */
    private static final int LEAF_REACH = 6;
    /** Sugar cane and cactus stop growing at three blocks. */
    private static final int FULL_STALK = 3;

    private WaterTerrain() {
    }

    private record Trunk(int x, int z, int base) {
    }

    /**
     * Removes whole trees whose trunk, branches or leaves reach into {@code target} between {@code y1} and {@code y2}, so
     * a camera band or a cut never leaves half a canopy. A leaf goes only when the nearest trunk is one being felled.
     * Returns the cells cleared.
     */
    static int fell(SiteShaping shape, DemoSite.Rect target, int y1, int y2) {
        List<Trunk> trunks = trunks(shape, target.grow(CANOPY_RADIUS * 2), y1 - TRUNK_SCAN_BELOW, y2 + CANOPY_HEIGHT);
        List<Trunk> felled = new ArrayList<>();
        for (Trunk trunk : trunks) {
            if (reaches(shape, trunk, target, y1, y2)) {
                felled.add(trunk);
            }
        }
        return clear(shape, trunks, felled);
    }

    private static List<Trunk> trunks(SiteShaping shape, DemoSite.Rect scan, int y1, int y2) {
        List<Trunk> trunks = new ArrayList<>();
        for (int x = scan.x1(); x <= scan.x2(); x++) {
            for (int z = scan.z1(); z <= scan.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    if (Tag.LOGS.isTagged(shape.block(x, y, z).getType()) && SiteShaping.groundBlock(shape.block(x, y - 1, z))) {
                        trunks.add(new Trunk(x, z, y));
                        break;
                    }
                }
            }
        }
        return trunks;
    }

    private static int clear(SiteShaping shape, List<Trunk> trunks, List<Trunk> felled) {
        int cleared = 0;
        BlockData air = Material.AIR.createBlockData();
        for (Trunk trunk : felled) {
            for (int x = trunk.x() - CANOPY_RADIUS; x <= trunk.x() + CANOPY_RADIUS; x++) {
                for (int z = trunk.z() - CANOPY_RADIUS; z <= trunk.z() + CANOPY_RADIUS; z++) {
                    if (nearest(trunks, x, z) != trunk) {
                        continue;
                    }
                    for (int y = trunk.base(); y <= trunk.base() + CANOPY_HEIGHT; y++) {
                        Block block = shape.block(x, y, z);
                        Material type = block.getType();
                        if (Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type) || type == Material.VINE || type == Material.COCOA
                                || type == Material.BEE_NEST) {
                            block.setBlockData(air, false);
                            cleared++;
                        }
                    }
                }
            }
            Block soil = shape.block(trunk.x(), trunk.base() - 1, trunk.z());
            if (soil.getType() == Material.DIRT || soil.getType() == Material.ROOTED_DIRT) {
                soil.setType(Material.GRASS_BLOCK, false);
            }
        }
        return cleared;
    }

    private static boolean reaches(SiteShaping shape, Trunk trunk, DemoSite.Rect target, int y1, int y2) {
        for (int x = trunk.x() - CANOPY_RADIUS; x <= trunk.x() + CANOPY_RADIUS; x++) {
            for (int z = trunk.z() - CANOPY_RADIUS; z <= trunk.z() + CANOPY_RADIUS; z++) {
                if (!target.contains(x, z)) {
                    continue;
                }
                for (int y = Math.max(y1, trunk.base()); y <= Math.min(y2, trunk.base() + CANOPY_HEIGHT); y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static Trunk nearest(List<Trunk> trunks, int x, int z) {
        Trunk best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (Trunk trunk : trunks) {
            int dx = trunk.x() - x;
            int dz = trunk.z() - z;
            int distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                best = trunk;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Plants taller than one block (tall grass, large ferns, double flowers, bushes) become air in the box. */
    static int clearTallPlants(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        int cleared = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if (SiteShaping.vegetation(type) && !SiteShaping.lowPlant(type) && !block.isLiquid()) {
                        block.setType(Material.AIR, false);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    /**
     * Water the dresser placed inside the work zones, put back one tick later. site-build's work-zone clean-out drains
     * every fluid outside a pad's own water rect, which on a shore takes the cove around the dock and the channel's
     * south end; the dresser's lake is part of the site, so it is restored before the settle reads the volume.
     */
    static void keepWater(SiteShaping shape, List<DemoSite.Box> zones) {
        List<int[]> cells = new ArrayList<>();
        List<BlockData> data = new ArrayList<>();
        for (DemoSite.Box zone : zones) {
            for (int x = zone.x1(); x <= zone.x2(); x++) {
                for (int y = zone.y1(); y <= zone.y2(); y++) {
                    for (int z = zone.z1(); z <= zone.z2(); z++) {
                        Block block = shape.block(x, y, z);
                        BlockData state = block.getBlockData();
                        boolean wet = block.getType() == Material.WATER || state instanceof Waterlogged logged && logged.isWaterlogged();
                        if (wet) {
                            cells.add(new int[] {x, y, z});
                            data.add(state.clone());
                        }
                    }
                }
            }
        }
        Plugin plugin = JavaPlugin.getProvidingPlugin(WaterTerrain.class);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (int index = 0; index < cells.size(); index++) {
                int[] cell = cells.get(index);
                Block block = shape.block(cell[0], cell[1], cell[2]);
                if (!block.getBlockData().equals(data.get(index))) {
                    block.setBlockData(data.get(index), false);
                }
            }
        });
    }

    /**
     * One tick after dressing (so after the work-zone clean-out), removes leaves that no longer reach a log within the
     * vanilla six steps through leaves. Felling and the clean-out leave such leaves behind, and once random ticks come
     * back they decay on their own, which changes the ring around the site after its snapshot and fails the dirty check.
     */
    static void dropOrphanLeaves(SiteShaping shape, DemoSite.Box area) {
        Plugin plugin = JavaPlugin.getProvidingPlugin(WaterTerrain.class);
        Bukkit.getScheduler().runTask(plugin, () -> dropOrphanLeavesNow(shape, area));
    }

    private static void dropOrphanLeavesNow(SiteShaping shape, DemoSite.Box area) {
        DemoSite.Box scan = area.grow(LEAF_REACH, LEAF_REACH, LEAF_REACH);
        int sizeX = scan.sizeX();
        int sizeY = scan.sizeY();
        int sizeZ = scan.sizeZ();
        byte[] distance = new byte[sizeX * sizeY * sizeZ];
        boolean[] leaf = new boolean[distance.length];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int index = (y * sizeZ + z) * sizeX + x;
                    Material type = shape.block(scan.x1() + x, scan.y1() + y, scan.z1() + z).getType();
                    distance[index] = (byte) (LEAF_REACH + 1);
                    if (Tag.LOGS.isTagged(type)) {
                        distance[index] = 0;
                        queue.add(index);
                    } else if (Tag.LEAVES.isTagged(type)) {
                        leaf[index] = true;
                    }
                }
            }
        }
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int index = queue.poll();
            int x = index % sizeX;
            int z = (index / sizeX) % sizeZ;
            int y = index / (sizeX * sizeZ);
            int next = distance[index] + 1;
            if (next > LEAF_REACH) {
                continue;
            }
            for (int[] step : steps) {
                int nx = x + step[0];
                int ny = y + step[1];
                int nz = z + step[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sizeX || ny >= sizeY || nz >= sizeZ) {
                    continue;
                }
                int neighbour = (ny * sizeZ + nz) * sizeX + nx;
                if (leaf[neighbour] && distance[neighbour] > next) {
                    distance[neighbour] = (byte) next;
                    queue.add(neighbour);
                }
            }
        }
        BlockData air = Material.AIR.createBlockData();
        for (int index = 0; index < distance.length; index++) {
            if (!leaf[index] || distance[index] <= LEAF_REACH) {
                continue;
            }
            int x = scan.x1() + index % sizeX;
            int z = scan.z1() + (index / sizeX) % sizeZ;
            int y = scan.y1() + index / (sizeX * sizeZ);
            if (!area.contains(x, y, z)) {
                continue;
            }
            Block block = shape.block(x, y, z);
            if (block.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()) {
                block.setBlockData(air, false);
            }
        }
    }

    /**
     * One tick after dressing, settles what random ticks would change in the ring R around the site (the ring bounds
     * minus the snapshot volume): sugar cane and cactus are grown to their full three blocks, kelp to its last age,
     * saplings go, and exposed dirt beside grass becomes grass. site-build freezes random ticks, but captures turn them
     * back on, and the restore's ring check compares R with how it stood when the site was activated.
     */
    static void settleRing(SiteShaping shape, DemoSite site) {
        Plugin plugin = JavaPlugin.getProvidingPlugin(WaterTerrain.class);
        Bukkit.getScheduler().runTask(plugin, () -> settleRingNow(shape, site.ringBounds(), site.snapshotVolume()));
    }

    private static void settleRingNow(SiteShaping shape, DemoSite.Box ring, DemoSite.Box volume) {
        for (int x = ring.x1(); x <= ring.x2(); x++) {
            for (int z = ring.z1(); z <= ring.z2(); z++) {
                for (int y = ring.y1(); y <= ring.y2(); y++) {
                    if (volume.contains(x, y, z)) {
                        continue;
                    }
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if (type == Material.SUGAR_CANE || type == Material.CACTUS) {
                        if (shape.block(x, y - 1, z).getType() != type) {
                            for (int up = 1; up < FULL_STALK; up++) {
                                Block above = shape.block(x, y + up, z);
                                if (above.getType().isAir()) {
                                    above.setType(type, false);
                                } else if (above.getType() != type) {
                                    break;
                                }
                            }
                        }
                    } else if (type == Material.KELP && block.getBlockData() instanceof Ageable kelp && kelp.getAge() < kelp.getMaximumAge()) {
                        kelp.setAge(kelp.getMaximumAge());
                        block.setBlockData(kelp, false);
                    } else if (Tag.SAPLINGS.isTagged(type)) {
                        block.setType(Material.AIR, false);
                    } else if (type == Material.DIRT && shape.block(x, y + 1, z).getType().isAir() && besideGrass(shape, x, y, z)) {
                        block.setType(Material.GRASS_BLOCK, false);
                    }
                }
            }
        }
    }

    private static boolean besideGrass(SiteShaping shape, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -3; dy <= 1; dy++) {
                    if (shape.block(x + dx, y + dy, z + dz).getType() == Material.GRASS_BLOCK) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Bends the contour lines of the dry ground in the area: each column takes the height its neighbour at a noise offset
     * of up to {@code amplitude} columns had (a domain warp over a {@code wavelength}), never more than {@code maxChange}
     * from where it stood. A slope keeps its fall but its one-block lips stop running straight; no height is invented.
     * Only soil and sand columns open to the sky change, their top material moves with them. Returns columns changed.
     */
    static int warp(SiteShaping shape, SiteShaping.Mask area, double amplitude, double wavelength, int maxChange, long seed) {
        DemoSite.Rect bounds = area.bounds();
        int margin = (int) Math.ceil(amplitude) + 1;
        DemoSite.Rect scan = bounds.grow(margin);
        int width = scan.x2() - scan.x1() + 1;
        int depth = scan.z2() - scan.z1() + 1;
        int[] heights = new int[width * depth];
        boolean[] usable = new boolean[width * depth];
        for (int x = scan.x1(); x <= scan.x2(); x++) {
            for (int z = scan.z1(); z <= scan.z2(); z++) {
                int index = (x - scan.x1()) * depth + (z - scan.z1());
                int ground = shape.ground(x, z);
                heights[index] = ground;
                usable[index] = shape.surface(x, z) == ground && WARPABLE.contains(shape.block(x, ground, z).getType());
            }
        }
        int changed = 0;
        for (int x = bounds.x1(); x <= bounds.x2(); x++) {
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                int index = (x - scan.x1()) * depth + (z - scan.z1());
                if (!area.contains(x, z) || !usable[index]) {
                    continue;
                }
                double wx = (SiteShaping.noise(seed, x / wavelength + 0.37, z / wavelength + 0.11) - 0.5) * 2 * amplitude;
                double wz = (SiteShaping.noise(seed ^ 0x5A5AL, x / wavelength + 0.73, z / wavelength + 0.59) - 0.5) * 2 * amplitude;
                int sx = Math.max(scan.x1(), Math.min(scan.x2(), (int) Math.round(x + wx)));
                int sz = Math.max(scan.z1(), Math.min(scan.z2(), (int) Math.round(z + wz)));
                int source = (sx - scan.x1()) * depth + (sz - scan.z1());
                if (!usable[source]) {
                    continue;
                }
                int now = heights[index];
                int target = Math.max(now - maxChange, Math.min(now + maxChange, heights[source]));
                if (target == now || !open(shape, x, now, z)) {
                    continue;
                }
                Material top = shape.block(x, now, z).getType();
                clearAbove(shape, x, now, z);
                if (target > now) {
                    Material under = top == Material.SAND || top == Material.GRAVEL ? top : Material.DIRT;
                    for (int y = now; y < target; y++) {
                        shape.set(x, y, z, under);
                    }
                } else {
                    for (int y = now; y > target; y--) {
                        shape.set(x, y, z, Material.AIR);
                    }
                }
                shape.set(x, target, z, top);
                changed++;
            }
        }
        return changed;
    }

    private static final Set<Material> WARPABLE = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT,
            Material.PODZOL, Material.SAND, Material.GRAVEL, Material.ROOTED_DIRT);

    /** No log, plank or other built block stands on the column within three above its top. */
    private static boolean open(SiteShaping shape, int x, int ground, int z) {
        for (int y = ground + 1; y <= ground + 3; y++) {
            Material type = shape.block(x, y, z).getType();
            if (!type.isAir() && !SiteShaping.vegetation(type)) {
                return false;
            }
        }
        return true;
    }

    private static void clearAbove(SiteShaping shape, int x, int ground, int z) {
        for (int y = ground + 1; y <= ground + 2; y++) {
            if (SiteShaping.vegetation(shape.block(x, y, z).getType()) && !shape.block(x, y, z).isLiquid()) {
                shape.set(x, y, z, Material.AIR);
            }
        }
    }

    /**
     * A lump of rock sitting in the ground, wider than tall, of the given stones picked per cell; with {@code sunk} it
     * starts a block lower so only its crown shows. Fills air, water and plants only.
     */
    static void boulder(SiteShaping shape, int x, int z, int size, boolean sunk, Material... stones) {
        long seed = shape.seed() ^ (x * 31L + z * 17L);
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                double reach = Math.hypot(dx, dz) + NaturalPlan.hash(seed, dx, dz) * 0.9;
                if (reach > size + 0.3) {
                    continue;
                }
                int ground = shape.ground(x + dx, z + dz);
                int height = (reach < size * 0.5 ? 2 : 1) + (size >= 3 && reach < 1.2 ? 1 : 0) - (sunk ? 1 : 0);
                for (int dy = sunk ? 0 : 1; dy <= height; dy++) {
                    Material stone = stones[(int) (NaturalPlan.hash(seed ^ (dy * 7L + 3), dx, dz) * stones.length)];
                    Block cell = shape.block(x + dx, ground + dy, z + dz);
                    if (dy == 0 || cell.isLiquid() || cell.getType().isAir() || SiteShaping.vegetation(cell.getType())) {
                        shape.set(x + dx, ground + dy, z + dz, stone);
                    }
                }
            }
        }
    }

    /**
     * A trunk lying on the ground along x or z, its end sunk where the ground rises, moss on some of it; stops at water
     * or anything standing in the way.
     */
    static void fallenLog(SiteShaping shape, int x, int z, int length, boolean alongX, Material log) {
        for (int step = 0; step < length; step++) {
            int cx = alongX ? x + step : x;
            int cz = alongX ? z : z + step;
            int ground = shape.ground(cx, cz);
            Block cell = shape.block(cx, ground + 1, cz);
            if (cell.isLiquid() || !cell.getType().isAir() && !SiteShaping.vegetation(cell.getType())) {
                return;
            }
            Orientable trunk = (Orientable) log.createBlockData();
            trunk.setAxis(alongX ? Axis.X : Axis.Z);
            cell.setBlockData(trunk, false);
            if (shape.block(cx, ground + 2, cz).getType().isAir() && NaturalPlan.hash(shape.seed() ^ 0x10C0L, cx, cz) < 0.45) {
                shape.set(cx, ground + 2, cz, Material.MOSS_CARPET);
            }
        }
    }

    /** Grass left under a solid block by a fill turns to dirt now rather than on the first random tick of a take. */
    static int buryGrass(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        int buried = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    if (block.getType() == Material.GRASS_BLOCK && shape.block(x, y + 1, z).getType().isOccluding()) {
                        block.setType(Material.DIRT, false);
                        buried++;
                    }
                }
            }
        }
        return buried;
    }
}
