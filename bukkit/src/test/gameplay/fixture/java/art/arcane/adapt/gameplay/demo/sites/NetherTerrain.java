package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.TreeType;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Fire;

/**
 * Shaping for the Nether sites. {@link SiteShaping#ground} scans down from the box top, which in the Nether starts inside
 * the roof or a cliff, so everything here finds the floor between a given top and bottom instead. Coordinates are
 * anchor-relative.
 */
final class NetherTerrain {
    static final BlockData AIR = Material.AIR.createBlockData();
    static final BlockData NETHERRACK = Material.NETHERRACK.createBlockData();
    static final BlockData LAVA = Material.LAVA.createBlockData();
    static final int ROOF = 126;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private NetherTerrain() {
    }

    /** Picks the block for one cell; depth 0 is the top block of the column, 1 the one below, and so on. */
    @FunctionalInterface
    interface Surface {
        BlockData pick(int x, int z, int depth);
    }

    /** The surface as a pad cover for {@link Nature#pad}; Nether floors take no worn variants. */
    static Nature.Cover cover(Surface surface) {
        return (x, z, depth, worn) -> surface.pick(x, z, depth);
    }

    static boolean floorBlock(Block block) {
        Material type = block.getType();
        return type.isSolid() && !SiteShaping.vegetation(type) && !tree(type);
    }

    static boolean tree(Material type) {
        return Tag.LOGS.isTagged(type) || Tag.WART_BLOCKS.isTagged(type) || type == Material.SHROOMLIGHT || type == Material.WEEPING_VINES
                || type == Material.WEEPING_VINES_PLANT || type == Material.TWISTING_VINES || type == Material.TWISTING_VINES_PLANT;
    }

    static boolean open(Block block) {
        return !floorBlock(block) && !block.isLiquid();
    }

    static boolean plantOrFire(Material type) {
        return SiteShaping.vegetation(type) || type == Material.FIRE || type == Material.SOUL_FIRE;
    }

    /**
     * Relative y of the floor of a column: the highest floor block between {@code top} and {@code bottom} with a non-floor
     * cell above it. {@code top + 1} when the whole range is rock (a wall), {@code bottom - 1} when it is all open.
     */
    static int floor(SiteShaping shape, int x, int z, int top, int bottom) {
        boolean above = !floorBlock(shape.block(x, top + 1, z));
        for (int y = top; y >= bottom; y--) {
            boolean here = floorBlock(shape.block(x, y, z));
            if (here && above) {
                return y;
            }
            above = !here;
        }
        boolean wall = true;
        for (int y = top; y >= bottom; y--) {
            if (!floorBlock(shape.block(x, y, z))) {
                wall = false;
                break;
            }
        }
        return wall ? top + 1 : bottom - 1;
    }

    private static boolean found(int floor, int top, int bottom) {
        return floor <= top && floor >= bottom;
    }

    /**
     * Rolls a levelled floor by a block outside the keep rects: columns whose floor is {@code level} with open air above
     * rise one where a seeded noise field is high and sink one where it is low, in soft mounds and hollows a few blocks
     * across. Columns next to lava are left alone so no flow opens. Returns columns changed.
     */
    static int roll(SiteShaping shape, DemoSite.Rect area, int level, List<DemoSite.Rect> keep, Surface surface, double share, long seed) {
        int changed = 0;
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                if (inAny(keep, x, z) || !floorBlock(shape.block(x, level, z)) || !open(shape.block(x, level + 1, z)) || !open(shape.block(x, level + 2, z))) {
                    continue;
                }
                if (nearLava(shape, x, level, z)) {
                    continue;
                }
                double field = rollField(seed, x, z);
                int high = 0;
                int low = 0;
                for (int[] side : SIDES) {
                    double next = rollField(seed, x + side[0], z + side[1]);
                    high += next > 1.0 - share * 0.6 ? 1 : 0;
                    low += next < share * 0.4 ? 1 : 0;
                }
                if (field > 1.0 - share * 0.6 && high >= 3) {
                    shape.set(x, level + 1, z, surface.pick(x, z, 0));
                    shape.set(x, level, z, surface.pick(x, z, 1));
                    changed++;
                } else if (field < share * 0.4 && low >= 3) {
                    shape.set(x, level, z, AIR);
                    shape.set(x, level - 1, z, surface.pick(x, z, 0));
                    changed++;
                }
            }
        }
        return changed;
    }

    private static double rollField(long seed, int x, int z) {
        return SiteShaping.noise(seed, x / 4.0 + 0.37, z / 4.0 + 0.61) * 0.85 + SiteShaping.noise(seed ^ 0x9L, x / 1.5, z / 1.5) * 0.15;
    }

    private static boolean nearLava(SiteShaping shape, int x, int y, int z) {
        for (int[] side : SIDES) {
            for (int dy = -1; dy <= 1; dy++) {
                if (shape.block(x + side[0], y + dy, z + side[1]).getType() == Material.LAVA) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean inAny(List<DemoSite.Rect> rects, int x, int z) {
        for (DemoSite.Rect rect : rects) {
            if (rect.contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A low mound on the floor around a centre: an irregular blob up to {@code height} blocks tall that falls off toward a
     * noisy rim about {@code radius} out, built only into open cells and topped with the surface. Columns in the keep-out
     * rects stay. Returns cells set.
     */
    static int mound(SiteShaping shape, int cx, int cz, double radius, int height, int top, int bottom, Surface surface, List<DemoSite.Rect> keepOut,
                     long seed) {
        int reach = (int) Math.ceil(radius * 1.4);
        int set = 0;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (inAny(keepOut, x, z)) {
                    continue;
                }
                double rim = radius * (0.7 + 0.6 * SiteShaping.noise(seed, x / 2.6 + 0.3, z / 2.6 + 0.7));
                double t = Math.hypot(x - cx, z - cz) / Math.max(1.0, rim);
                if (t >= 1.0) {
                    continue;
                }
                int h = (int) Math.round(height * (1.0 - t * t) + (SiteShaping.noise(seed ^ 0x3L, x / 1.3, z / 1.3) - 0.5));
                if (h <= 0) {
                    continue;
                }
                int floor = floor(shape, x, z, top, bottom);
                if (!found(floor, top, bottom)) {
                    continue;
                }
                for (int dy = 1; dy <= h; dy++) {
                    Block block = shape.block(x, floor + dy, z);
                    if (!open(block) || block.getType() == Material.LAVA) {
                        break;
                    }
                    shape.set(x, floor + dy, z, surface.pick(x, z, h - dy));
                    set++;
                }
                if (floorBlock(shape.block(x, floor, z))) {
                    shape.set(x, floor, z, surface.pick(x, z, h));
                }
            }
        }
        return set;
    }

    /**
     * A shallow hollow: inside a noisy rim about {@code radius} out the floor sinks one block and its new top becomes
     * {@code bed}. Columns beside lava or in the keep-out rects stay. Returns columns sunk.
     */
    static int hollow(SiteShaping shape, int cx, int cz, double radius, int top, int bottom, BlockData bed, List<DemoSite.Rect> keepOut, long seed) {
        int reach = (int) Math.ceil(radius * 1.4);
        int sunk = 0;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (inAny(keepOut, x, z)) {
                    continue;
                }
                double rim = radius * (0.7 + 0.6 * SiteShaping.noise(seed, x / 2.2 + 0.1, z / 2.2 + 0.9));
                if (Math.hypot(x - cx, z - cz) >= rim) {
                    continue;
                }
                int floor = floor(shape, x, z, top, bottom);
                if (!found(floor, top, bottom) || nearLava(shape, x, floor, z) || !open(shape.block(x, floor + 1, z))) {
                    continue;
                }
                clearPlant(shape, x, floor + 1, z);
                shape.set(x, floor, z, AIR);
                shape.set(x, floor - 1, z, bed);
                sunk++;
            }
        }
        return sunk;
    }

    /** Patches of {@code block} in the floor top inside a noisy rim around a centre, without changing the height. */
    static int patch(SiteShaping shape, int cx, int cz, double radius, int top, int bottom, BlockData block, List<DemoSite.Rect> keepOut, long seed) {
        int reach = (int) Math.ceil(radius * 1.4);
        int set = 0;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (inAny(keepOut, x, z)) {
                    continue;
                }
                double rim = radius * (0.6 + 0.8 * SiteShaping.noise(seed, x / 2.0 + 0.5, z / 2.0 + 0.5));
                if (Math.hypot(x - cx, z - cz) >= rim) {
                    continue;
                }
                int floor = floor(shape, x, z, top, bottom);
                if (found(floor, top, bottom) && floorBlock(shape.block(x, floor, z))) {
                    shape.set(x, floor, z, block);
                    set++;
                }
            }
        }
        return set;
    }

    /**
     * Plants in drifts ({@link NaturalPlan#drift}) on the floor of each column of the area, only where the cell above the
     * floor is open air and the plant can stand there. Returns plants placed.
     */
    static int flora(SiteShaping shape, SiteShaping.Mask area, int top, int bottom, double density, double clump, Nature.Flora flora, long seed) {
        int placed = 0;
        for (SiteShaping.Point point : NaturalPlan.drift(area, density, clump, seed)) {
            int floor = floor(shape, point.x(), point.z(), top, bottom);
            if (!found(floor, top, bottom)) {
                continue;
            }
            Block above = shape.block(point.x(), floor + 1, point.z());
            if (!above.getType().isAir()) {
                continue;
            }
            BlockData data = flora.pick(NaturalPlan.hash(seed ^ 0xF1L, point.x(), point.z())).createBlockData();
            if (data.isSupported(above)) {
                above.setBlockData(data, false);
                placed++;
            }
        }
        return placed;
    }

    /**
     * A burning patch on the floor of a column: fire (soul fire on soul sand or soil) on the floor block when it is
     * netherrack, soul sand or soul soil and the cell above is open. Fire is set to its last age so it never ticks on.
     */
    static boolean fire(SiteShaping shape, int x, int z, int top, int bottom) {
        int floor = floor(shape, x, z, top, bottom);
        if (!found(floor, top, bottom) || !shape.block(x, floor + 1, z).getType().isAir()) {
            return false;
        }
        Material base = shape.block(x, floor, z).getType();
        if (base == Material.SOUL_SAND || base == Material.SOUL_SOIL) {
            shape.set(x, floor + 1, z, Material.SOUL_FIRE);
            return true;
        }
        if (base != Material.NETHERRACK) {
            return false;
        }
        Fire fire = (Fire) Material.FIRE.createBlockData();
        fire.setAge(fire.getMaximumAge());
        shape.set(x, floor + 1, z, fire);
        return true;
    }

    /**
     * Fires the way they burn in the wastes: single cells and pairs scattered over the floor of the area at whatever height
     * the floor has, at least {@code spacing} apart and never in a keep-out rect, so they never line up along one ledge.
     * Returns fires lit.
     */
    static int scatterFires(SiteShaping shape, DemoSite.Rect area, int count, double spacing, int top, int bottom, List<DemoSite.Rect> keepOut,
                            long seed) {
        Random random = new Random(seed ^ 0xF17EL);
        List<int[]> lit = new ArrayList<>();
        int placed = 0;
        for (int attempt = 0; attempt < count * 30 && lit.size() < count; attempt++) {
            int x = area.x1() + random.nextInt(area.x2() - area.x1() + 1);
            int z = area.z1() + random.nextInt(area.z2() - area.z1() + 1);
            if (inAny(keepOut, x, z) || crowded(lit, x, z, spacing)) {
                continue;
            }
            if (!fire(shape, x, z, top, bottom)) {
                continue;
            }
            lit.add(new int[] {x, z});
            placed++;
            if (random.nextDouble() < 0.35) {
                int[] side = SIDES[random.nextInt(SIDES.length)];
                if (!inAny(keepOut, x + side[0], z + side[1]) && fire(shape, x + side[0], z + side[1], top, bottom)) {
                    placed++;
                }
            }
        }
        return placed;
    }

    private static boolean crowded(List<int[]> points, int x, int z, double spacing) {
        for (int[] point : points) {
            double dx = point[0] - x;
            double dz = point[1] - z;
            if (dx * dx + dz * dz < spacing * spacing) {
                return true;
            }
        }
        return false;
    }

    /**
     * Loose stone lying on the floor: up to {@code count} lumps at least {@code spacing} apart in the area, each one to
     * three columns across and one or two blocks high with a ragged outline, built only into open cells from the mix.
     * Columns in the keep-out rects stay. Returns cells set.
     */
    static int rubble(SiteShaping shape, DemoSite.Rect area, int count, double spacing, int top, int bottom, List<BlockData> mix,
                      List<DemoSite.Rect> keepOut, long seed) {
        Random random = new Random(seed ^ 0x2B1EL);
        List<int[]> lumps = new ArrayList<>();
        int set = 0;
        for (int attempt = 0; attempt < count * 30 && lumps.size() < count; attempt++) {
            int cx = area.x1() + random.nextInt(area.x2() - area.x1() + 1);
            int cz = area.z1() + random.nextInt(area.z2() - area.z1() + 1);
            if (inAny(keepOut, cx, cz) || crowded(lumps, cx, cz, spacing)) {
                continue;
            }
            int centre = floor(shape, cx, cz, top, bottom);
            if (!found(centre, top, bottom) || !open(shape.block(cx, centre + 1, cz)) || nearLava(shape, cx, centre, cz)) {
                continue;
            }
            lumps.add(new int[] {cx, cz});
            double radius = 0.8 + random.nextDouble() * 1.2;
            int height = random.nextDouble() < 0.4 ? 2 : 1;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    double reach = radius * (0.6 + 0.8 * hash(seed, x, 7, z));
                    if (Math.hypot(dx, dz) > reach || inAny(keepOut, x, z)) {
                        continue;
                    }
                    int floor = floor(shape, x, z, centre + 1, centre - 2);
                    if (!found(floor, centre + 1, centre - 2)) {
                        continue;
                    }
                    int h = dx == 0 && dz == 0 ? height : Math.min(height, hash(seed ^ 0x3L, x, 1, z) < 0.35 ? 2 : 1);
                    for (int dy = 1; dy <= h; dy++) {
                        Block block = shape.block(x, floor + dy, z);
                        if (!open(block) || block.getType() == Material.LAVA) {
                            break;
                        }
                        shape.set(x, floor + dy, z, mix.get((int) (hash(seed ^ 0x9L, x, floor + dy, z) * mix.size())));
                        set++;
                    }
                }
            }
        }
        return set;
    }

    /**
     * Ore weathering out of exposed rock: up to {@code count} netherrack cells in the box that face open air become a
     * cluster of one to four ore cells following the rock, at least {@code spacing} apart, never in a keep-out rect.
     * Returns cells set.
     */
    static int ore(SiteShaping shape, DemoSite.Box box, List<DemoSite.Rect> keepOut, int count, double spacing, Material ore, long seed) {
        List<int[]> candidates = new ArrayList<>();
        for (int y = box.y1(); y <= box.y2(); y++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int x = box.x1(); x <= box.x2(); x++) {
                    if (inAny(keepOut, x, z) || shape.block(x, y, z).getType() != Material.NETHERRACK || hash(seed, x, y, z) >= 0.2) {
                        continue;
                    }
                    boolean exposed = false;
                    for (int[] side : SIDES) {
                        exposed |= shape.block(x + side[0], y, z + side[1]).getType().isAir();
                    }
                    exposed |= shape.block(x, y + 1, z).getType().isAir();
                    if (exposed) {
                        candidates.add(new int[] {x, y, z});
                    }
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(hash(seed ^ 0x77L, a[0], a[1], a[2]), hash(seed ^ 0x77L, b[0], b[1], b[2])));
        List<int[]> chosen = new ArrayList<>();
        int set = 0;
        for (int[] candidate : candidates) {
            if (chosen.size() >= count) {
                break;
            }
            boolean free = true;
            for (int[] other : chosen) {
                double dx = other[0] - candidate[0];
                double dy = other[1] - candidate[1];
                double dz = other[2] - candidate[2];
                free &= dx * dx + dy * dy + dz * dz >= spacing * spacing;
            }
            if (!free) {
                continue;
            }
            chosen.add(candidate);
            for (int[] cell : new int[][] {{0, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 0, -1}, {-1, 1, 0}}) {
                int x = candidate[0] + cell[0];
                int y = candidate[1] + cell[1];
                int z = candidate[2] + cell[2];
                boolean centre = cell[0] == 0 && cell[1] == 0 && cell[2] == 0;
                if (shape.block(x, y, z).getType() == Material.NETHERRACK && (centre || hash(seed ^ 0x5L, x, y, z) < 0.45)) {
                    shape.set(x, y, z, ore);
                    set++;
                }
            }
        }
        return set;
    }

    /**
     * Shroomlights in the caps of the fungi left standing in the box: wart blocks with open air under them turn to
     * shroomlight by a seeded share, the way vanilla caps carry them, so the forest lights the floor from blocks a viewer
     * can see hanging in the canopy. Returns blocks changed.
     */
    static int lightCaps(SiteShaping shape, DemoSite.Box box, double share, long seed) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (!Tag.WART_BLOCKS.isTagged(type) || !shape.block(x, y - 1, z).getType().isAir() || hash(seed, x, y, z) >= share) {
                        continue;
                    }
                    shape.set(x, y, z, Material.SHROOMLIGHT);
                    changed++;
                }
            }
        }
        return changed;
    }

    /** A torch standing on the floor of a column, where the cell above the floor is open air. */
    static boolean torch(SiteShaping shape, int x, int z, int top, int bottom) {
        int floor = floor(shape, x, z, top, bottom);
        if (!found(floor, top, bottom) || !shape.block(x, floor + 1, z).getType().isAir()) {
            return false;
        }
        shape.set(x, floor + 1, z, Material.TORCH);
        return true;
    }

    /**
     * Weeping vines hanging from the caps in the box: under a share of the wart blocks with at least three open cells
     * below, a strand one to four long, tip at full age. Columns in the keep-out rects stay bare. Returns strands hung.
     */
    static int weep(SiteShaping shape, DemoSite.Box box, List<DemoSite.Rect> keepOut, double share, long seed) {
        int hung = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                if (inAny(keepOut, x, z)) {
                    continue;
                }
                for (int y = box.y1(); y <= box.y2(); y++) {
                    if (shape.block(x, y, z).getType() != Material.NETHER_WART_BLOCK || hash(seed, x, y, z) >= share) {
                        continue;
                    }
                    int room = 0;
                    while (room < 8 && shape.block(x, y - 1 - room, z).getType().isAir()) {
                        room++;
                    }
                    if (room < 3) {
                        continue;
                    }
                    int length = Math.min(room - 2, 1 + (int) (hash(seed ^ 0x1L, x, y, z) * 4));
                    for (int i = 1; i < length; i++) {
                        shape.set(x, y - i, z, Material.WEEPING_VINES_PLANT);
                    }
                    Ageable tip = (Ageable) Material.WEEPING_VINES.createBlockData();
                    tip.setAge(tip.getMaximumAge());
                    shape.set(x, y - length, z, tip);
                    hung++;
                }
            }
        }
        return hung;
    }

    /**
     * A fossil weathering out of the floor, the shape the game's own Nether fossils have: a spine of bone blocks along the
     * axis from (x, z), half sunk, with a pair of ribs every other block that arch up and in over it, highest in the
     * middle of the spine. Cells go only into open space or soul ground. Returns cells set.
     */
    static int fossil(SiteShaping shape, int x, int z, boolean alongX, int length, int top, int bottom, List<DemoSite.Rect> keepOut) {
        int set = 0;
        Orientable spine = (Orientable) Material.BONE_BLOCK.createBlockData();
        spine.setAxis(alongX ? Axis.X : Axis.Z);
        BlockData upright = Material.BONE_BLOCK.createBlockData();
        ((Orientable) upright).setAxis(Axis.Y);
        Orientable across = (Orientable) Material.BONE_BLOCK.createBlockData();
        across.setAxis(alongX ? Axis.Z : Axis.X);
        for (int step = 0; step < length; step++) {
            int sx = x + (alongX ? step : 0);
            int sz = z + (alongX ? 0 : step);
            if (inAny(keepOut, sx, sz)) {
                continue;
            }
            int floor = floor(shape, sx, sz, top, bottom);
            if (!found(floor, top, bottom)) {
                continue;
            }
            set += boneAt(shape, sx, floor, sz, spine);
            if (step % 2 != 1) {
                continue;
            }
            double middle = 1.0 - Math.abs(step - (length - 1) / 2.0) / Math.max(1.0, length / 2.0);
            int height = 1 + (int) Math.round(middle * 2.0);
            for (int side : new int[] {-1, 1}) {
                int rx = sx + (alongX ? 0 : side * 2);
                int rz = sz + (alongX ? side * 2 : 0);
                if (inAny(keepOut, rx, rz)) {
                    continue;
                }
                int base = floor(shape, rx, rz, floor + 2, floor - 2);
                if (!found(base, floor + 2, floor - 2)) {
                    continue;
                }
                for (int dy = 0; dy <= height; dy++) {
                    set += boneAt(shape, rx, base + dy, rz, upright);
                }
                int cx = sx + (alongX ? 0 : side);
                int cz = sz + (alongX ? side : 0);
                if (!inAny(keepOut, cx, cz)) {
                    set += boneAt(shape, cx, base + height + 1, cz, across);
                }
            }
        }
        return set;
    }

    private static int boneAt(SiteShaping shape, int x, int y, int z, BlockData bone) {
        Material type = shape.block(x, y, z).getType();
        if (open(shape.block(x, y, z)) && type != Material.LAVA || type == Material.SOUL_SAND || type == Material.SOUL_SOIL) {
            clearPlant(shape, x, y, z);
            shape.set(x, y, z, bone);
            return 1;
        }
        return 0;
    }

    /**
     * Value noise warped by a second field and given a fine octave, so thresholds on it draw ragged blobs instead of the
     * lattice-aligned squares plain value noise gives.
     */
    static double organic(long seed, double x, double z, double scale) {
        double wx = (SiteShaping.noise(seed ^ 0xA1L, x / (scale * 1.7) + 0.3, z / (scale * 1.7) + 0.8) - 0.5) * 2.2;
        double wz = (SiteShaping.noise(seed ^ 0xA2L, x / (scale * 1.7) + 0.6, z / (scale * 1.7) + 0.1) - 0.5) * 2.2;
        return SiteShaping.noise(seed, x / scale + wx, z / scale + wz) * 0.75 + SiteShaping.noise(seed ^ 0xA3L, x / (scale * 0.4), z / (scale * 0.4)) * 0.25;
    }

    /**
     * Fells every huge fungus whose stem stands in the rect between y1 and y2: the stem and every tree block (wart,
     * shroomlight, vines, stems) connected to it within four columns of a felled stem column go, so no canopy is left
     * hanging in the air. Returns blocks removed.
     */
    static int fell(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> stems = new HashSet<>();
        Set<Long> seen = new HashSet<>();
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    if (Tag.LOGS.isTagged(shape.block(x, y, z).getType())) {
                        queue.add(new int[] {x, y, z});
                        seen.add(cellKey(x, y, z));
                        stems.add(key(x, z));
                    }
                }
            }
        }
        int removed = 0;
        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            Block block = shape.block(cell[0], cell[1], cell[2]);
            if (!tree(block.getType())) {
                continue;
            }
            if (Tag.LOGS.isTagged(block.getType())) {
                stems.add(key(cell[0], cell[2]));
            }
            block.setBlockData(AIR, false);
            removed++;
            for (int[] step : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                int nx = cell[0] + step[0];
                int ny = cell[1] + step[1];
                int nz = cell[2] + step[2];
                if (ny > y2 + 32 || ny < y1 - 2 || !seen.add(cellKey(nx, ny, nz))) {
                    continue;
                }
                Material next = shape.block(nx, ny, nz).getType();
                if (!tree(next) || !nearStem(stems, nx, nz, 4)) {
                    continue;
                }
                queue.add(new int[] {nx, ny, nz});
            }
        }
        return removed;
    }

    private static boolean nearStem(Set<Long> stems, int x, int z, int reach) {
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (stems.contains(key(x + dx, z + dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long cellKey(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    private static void clearPlant(SiteShaping shape, int x, int y, int z) {
        Block block = shape.block(x, y, z);
        if (plantOrFire(block.getType())) {
            block.setBlockData(AIR, false);
        }
    }

    static int clearGrowth(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        int cleared = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if (plantOrFire(type) || tree(type)) {
                        block.setBlockData(AIR, false);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    /** Clears every non-air cell in the relative box (camera bands, headroom). */
    static int open(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        int cleared = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    if (!block.getType().isAir()) {
                        block.setBlockData(AIR, false);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    /**
     * Removes flowing lava in the box and seals each lava source that would flow (open cell beside or below) with netherrack,
     * so nothing in the snapshot volume keeps moving. Returns the cells changed.
     */
    static int stillLava(SiteShaping shape, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int y = box.y1(); y <= box.y2(); y++) {
                for (int z = box.z1(); z <= box.z2(); z++) {
                    Block block = shape.block(x, y, z);
                    if (block.getType() == Material.LAVA && block.getBlockData() instanceof Levelled levelled && levelled.getLevel() != 0) {
                        block.setBlockData(AIR, false);
                        changed++;
                    }
                }
            }
        }
        for (int pass = 0; pass < 3; pass++) {
            for (int x = box.x1(); x <= box.x2(); x++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    for (int z = box.z1(); z <= box.z2(); z++) {
                        Block block = shape.block(x, y, z);
                        if (block.getType() != Material.LAVA) {
                            continue;
                        }
                        boolean flows = open(shape.block(x, y - 1, z));
                        for (int[] side : SIDES) {
                            flows |= open(shape.block(x + side[0], y, z + side[1]));
                        }
                        if (flows) {
                            block.setBlockData(NETHERRACK, false);
                            changed++;
                        }
                    }
                }
            }
        }
        return changed;
    }

    /** Removes fire in the box (fire ages and would move the digest). */
    static int putOutFire(SiteShaping shape, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int y = box.y1(); y <= box.y2(); y++) {
                for (int z = box.z1(); z <= box.z2(); z++) {
                    Block block = shape.block(x, y, z);
                    if (block.getType() == Material.FIRE || block.getType() == Material.SOUL_FIRE) {
                        block.setBlockData(AIR, false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** Puts out fire in every work zone of the site (S8: no fire in W). */
    static void putOutFires(SiteShaping shape, DemoSite site) {
        for (DemoSite.Box zone : site.workZones()) {
            putOutFire(shape, zone);
        }
    }

    /**
     * A still lava pool: every open cell from a column's floor up to {@code surfaceY} becomes a lava source, for the columns
     * of the mask whose floor lies below the surface. Any open cell beside the pool at pool height is filled with the
     * bank block down to its floor, so no source has anywhere to flow. Returns the pool columns.
     */
    static List<SiteShaping.Point> pool(SiteShaping shape, SiteShaping.Mask mask, int surfaceY, int bottom, Surface bank) {
        List<SiteShaping.Point> columns = new ArrayList<>();
        Set<Long> inPool = new HashSet<>();
        for (SiteShaping.Point point : mask.points()) {
            int floor = floor(shape, point.x(), point.z(), surfaceY + 6, bottom);
            if (floor >= surfaceY || floor < bottom) {
                continue;
            }
            columns.add(point);
            inPool.add(key(point.x(), point.z()));
        }
        for (SiteShaping.Point point : columns) {
            int floor = floor(shape, point.x(), point.z(), surfaceY + 6, bottom);
            for (int y = floor + 1; y <= surfaceY; y++) {
                shape.set(point.x(), y, point.z(), LAVA);
            }
            for (int y = surfaceY + 1; y <= surfaceY + 2; y++) {
                clearPlant(shape, point.x(), y, point.z());
            }
        }
        for (SiteShaping.Point point : columns) {
            for (int[] side : SIDES) {
                int nx = point.x() + side[0];
                int nz = point.z() + side[1];
                if (inPool.contains(key(nx, nz))) {
                    continue;
                }
                for (int y = surfaceY; y >= bottom; y--) {
                    Block block = shape.block(nx, y, nz);
                    if (floorBlock(block)) {
                        break;
                    }
                    block.setBlockData(bank.pick(nx, nz, surfaceY - y), false);
                }
            }
        }
        return columns;
    }

    /**
     * Fills small lava pockets in the floor: every group of connected lava cells at the surface between {@code top} and
     * {@code bottom} inside the area with at most {@code maxCells} cells becomes the surface, and the remaining pools lose
     * the one-cell tips that stick out of them, so no pool keeps a stepped or L-shaped edge. Lava is never added.
     * Returns cells filled.
     */
    static int fillPockets(SiteShaping shape, DemoSite.Rect area, int top, int bottom, int maxCells, Surface surface) {
        Set<Long> seen = new HashSet<>();
        int filled = 0;
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                for (int y = top; y >= bottom; y--) {
                    if (!surfaceLava(shape, x, y, z) || !seen.add(cellKey(x, y, z))) {
                        continue;
                    }
                    List<int[]> group = new ArrayList<>();
                    ArrayDeque<int[]> queue = new ArrayDeque<>();
                    queue.add(new int[] {x, y, z});
                    while (!queue.isEmpty() && group.size() <= maxCells) {
                        int[] cell = queue.poll();
                        group.add(cell);
                        for (int[] side : SIDES) {
                            int nx = cell[0] + side[0];
                            int nz = cell[2] + side[1];
                            if (area.contains(nx, nz) && surfaceLava(shape, nx, cell[1], nz) && seen.add(cellKey(nx, cell[1], nz))) {
                                queue.add(new int[] {nx, cell[1], nz});
                            }
                        }
                    }
                    if (group.size() > maxCells || !queue.isEmpty()) {
                        continue;
                    }
                    for (int[] cell : group) {
                        shape.set(cell[0], cell[1], cell[2], surface.pick(cell[0], cell[2], 0));
                        filled++;
                    }
                }
            }
        }
        for (int pass = 0; pass < 2; pass++) {
            List<int[]> tips = new ArrayList<>();
            for (int x = area.x1(); x <= area.x2(); x++) {
                for (int z = area.z1(); z <= area.z2(); z++) {
                    for (int y = top; y >= bottom; y--) {
                        if (!surfaceLava(shape, x, y, z)) {
                            continue;
                        }
                        int lava = 0;
                        for (int[] side : SIDES) {
                            lava += shape.block(x + side[0], y, z + side[1]).getType() == Material.LAVA ? 1 : 0;
                        }
                        if (lava <= 1) {
                            tips.add(new int[] {x, y, z});
                        }
                    }
                }
            }
            for (int[] cell : tips) {
                shape.set(cell[0], cell[1], cell[2], surface.pick(cell[0], cell[2], 0));
                filled++;
            }
        }
        return filled;
    }

    private static boolean surfaceLava(SiteShaping shape, int x, int y, int z) {
        return shape.block(x, y, z).getType() == Material.LAVA && !floorBlock(shape.block(x, y + 1, z)) && shape.block(x, y + 1, z).getType() != Material.LAVA;
    }

    /** Lowers every mask column whose floor lies between {@code floorY} and {@code top} down to {@code floorY}, ready for a pool. */
    static void carve(SiteShaping shape, SiteShaping.Mask mask, int floorY, int top) {
        for (SiteShaping.Point point : mask.points()) {
            int floor = floor(shape, point.x(), point.z(), top, floorY - 6);
            if (floor > top || floor <= floorY) {
                continue;
            }
            for (int y = floorY + 1; y <= floor; y++) {
                shape.block(point.x(), y, point.z()).setBlockData(AIR, false);
            }
        }
    }

    /**
     * Sets every weeping and twisting vine head in the box to its full age, so random ticks cannot grow it while the stage
     * checks the volume and its ring.
     */
    static int matureVines(SiteShaping shape, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int y = box.y1(); y <= box.y2(); y++) {
                for (int z = box.z1(); z <= box.z2(); z++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if ((type == Material.WEEPING_VINES || type == Material.TWISTING_VINES) && block.getBlockData() instanceof Ageable ageable
                            && ageable.getAge() != ageable.getMaximumAge()) {
                        ageable.setAge(ageable.getMaximumAge());
                        block.setBlockData(ageable, false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** {@link #stillVolume} grown far enough sideways to cover the ring the stage checks. */
    static DemoSite.Box ringVolume(DemoSite site) {
        DemoSite.Box volume = stillVolume(site);
        return new DemoSite.Box(volume.x1() - 8, volume.y1() - 4, volume.z1() - 8, volume.x2() + 8, volume.y2(), volume.z2() + 8);
    }

    /**
     * Light seams in exposed rock: up to {@code count} netherrack (or blackstone, basalt) cells in the box that face open
     * air on their south or east side become a small cluster of {@code light}, at least {@code spacing} apart and never in
     * a keep-out rect. In the Nether glowstone grows out of the rock like this, so the backdrop and the floor near it are
     * lit from blocks a viewer can see are attached. Cells are tried in a seeded order so the seams spread over the box.
     * Returns the cells set.
     */
    static int lightSeams(SiteShaping shape, DemoSite.Box box, List<DemoSite.Rect> keepOut, int count, double spacing, Material light, long seed) {
        List<int[]> candidates = new ArrayList<>();
        for (int y = box.y1(); y <= box.y2(); y++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int x = box.x1(); x <= box.x2(); x++) {
                    if (inAny(keepOut, x, z)) {
                        continue;
                    }
                    Material type = shape.block(x, y, z).getType();
                    if (type != Material.NETHERRACK && type != Material.BLACKSTONE && type != Material.BASALT) {
                        continue;
                    }
                    boolean faces = shape.block(x, y, z + 1).getType().isAir() || shape.block(x + 1, y, z).getType().isAir()
                            || shape.block(x - 1, y, z).getType().isAir();
                    boolean wall = floorBlock(shape.block(x, y + 1, z)) || floorBlock(shape.block(x, y - 1, z));
                    if (faces && wall && hash(seed, x, y, z) < 0.25) {
                        candidates.add(new int[] {x, y, z});
                    }
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(hash(seed ^ 0x77L, a[0], a[1], a[2]), hash(seed ^ 0x77L, b[0], b[1], b[2])));
        List<int[]> chosen = new ArrayList<>();
        int set = 0;
        for (int[] candidate : candidates) {
            if (chosen.size() >= count) {
                break;
            }
            boolean free = true;
            for (int[] other : chosen) {
                double dx = other[0] - candidate[0];
                double dy = other[1] - candidate[1];
                double dz = other[2] - candidate[2];
                if (dx * dx + dy * dy + dz * dz < spacing * spacing) {
                    free = false;
                    break;
                }
            }
            if (!free) {
                continue;
            }
            chosen.add(candidate);
            int x = candidate[0];
            int y = candidate[1];
            int z = candidate[2];
            for (int[] cell : new int[][] {{0, 0, 0}, {0, 1, 0}, {1, 0, 0}, {0, 0, -1}, {-1, -1, 0}, {0, -1, 0}}) {
                Material there = shape.block(x + cell[0], y + cell[1], z + cell[2]).getType();
                boolean centre = cell[0] == 0 && cell[1] == 0 && cell[2] == 0;
                boolean rock = there == Material.NETHERRACK || there == Material.BLACKSTONE || there == Material.BASALT;
                if (centre || rock && hash(seed ^ 0x5L, x + cell[0], y + cell[1], z + cell[2]) < 0.6) {
                    shape.set(x + cell[0], y + cell[1], z + cell[2], light);
                    set++;
                }
            }
        }
        return set;
    }

    /**
     * Glowstone hanging from a rock ceiling: up to {@code count} open cells in the box with netherrack (or blackstone,
     * basalt) directly above and at least four open cells below grow a small drip of glowstone, at least {@code spacing}
     * apart and never over a keep-out rect. This is how glowstone grows in the Nether, so the light comes from a ceiling a
     * viewer can see. Returns the cells set.
     */
    static int hangGlow(SiteShaping shape, DemoSite.Box box, List<DemoSite.Rect> keepOut, int count, double spacing, long seed) {
        List<int[]> candidates = new ArrayList<>();
        for (int y = box.y1(); y <= box.y2(); y++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int x = box.x1(); x <= box.x2(); x++) {
                    if (inAny(keepOut, x, z) || !shape.block(x, y, z).getType().isAir() || hash(seed, x, y, z) >= 0.3) {
                        continue;
                    }
                    Material roof = shape.block(x, y + 1, z).getType();
                    if (roof != Material.NETHERRACK && roof != Material.BLACKSTONE && roof != Material.BASALT) {
                        continue;
                    }
                    boolean hangs = true;
                    for (int dy = 1; dy <= 4; dy++) {
                        hangs &= shape.block(x, y - dy, z).getType().isAir();
                    }
                    if (hangs) {
                        candidates.add(new int[] {x, y, z});
                    }
                }
            }
        }
        candidates.sort((a, b) -> Double.compare(hash(seed ^ 0x77L, a[0], a[1], a[2]), hash(seed ^ 0x77L, b[0], b[1], b[2])));
        List<int[]> chosen = new ArrayList<>();
        int set = 0;
        for (int[] candidate : candidates) {
            if (chosen.size() >= count) {
                break;
            }
            boolean free = true;
            for (int[] other : chosen) {
                double dx = other[0] - candidate[0];
                double dz = other[2] - candidate[2];
                free &= dx * dx + dz * dz >= spacing * spacing;
            }
            if (!free) {
                continue;
            }
            chosen.add(candidate);
            int x = candidate[0];
            int y = candidate[1];
            int z = candidate[2];
            for (int dy = 0; dy >= -3; dy--) {
                double reach = 1.9 + dy * 0.55 + hash(seed ^ 0x9L, x, y + dy, z) * 0.6;
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        double chance = 1.0 - Math.sqrt(dx * dx + dz * dz) / Math.max(0.1, reach);
                        Block block = shape.block(x + dx, y + dy, z + dz);
                        Block above = shape.block(x + dx, y + dy + 1, z + dz);
                        boolean held = dy == 0 ? !above.getType().isAir() : above.getType() == Material.GLOWSTONE;
                        boolean core = dx == 0 && dz == 0 && dy >= -1;
                        if (block.getType().isAir() && held && (core || hash(seed ^ 0x5L, x + dx, y + dy, z + dz) < chance)) {
                            block.setBlockData(Material.GLOWSTONE.createBlockData(), false);
                            set++;
                        }
                    }
                }
            }
        }
        return set;
    }

    private static double hash(long seed, int x, int y, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xD1B54A32D192ED03L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** A basalt pillar on the floor of a column, about {@code height} tall, with a seeded ragged outline; stops at the roof. */
    static void pillar(SiteShaping shape, int x, int z, int height, int top, int bottom, Random random) {
        int floor = floor(shape, x, z, top, bottom);
        if (!found(floor, top, bottom)) {
            return;
        }
        BlockData basalt = basalt();
        int[][] cells = {{0, 0}, {1, 0}, {0, 1}, {1, 1}};
        for (int[] cell : cells) {
            int h = cell[0] == 0 && cell[1] == 0 ? height : height - 1 - random.nextInt(Math.max(1, height / 2));
            int px = x + cell[0];
            int pz = z + cell[1];
            int base = floor(shape, px, pz, floor + 3, bottom);
            for (int y = base + 1; y <= floor + h; y++) {
                Block block = shape.block(px, y, pz);
                if (floorBlock(block)) {
                    break;
                }
                block.setBlockData(basalt, false);
            }
        }
    }

    /** Grows a huge fungus of the species on the floor of a column; the ground becomes the matching nylium first. */
    static boolean fungus(SiteShaping shape, int x, int z, int top, int bottom, TreeType species, Random random) {
        int floor = floor(shape, x, z, top, bottom);
        if (!found(floor, top, bottom)) {
            return false;
        }
        Material nylium = species == TreeType.WARPED_FUNGUS ? Material.WARPED_NYLIUM : Material.CRIMSON_NYLIUM;
        shape.set(x, floor, z, nylium);
        clearPlant(shape, x, floor + 1, z);
        DemoSite.Cell anchor = shape.anchor();
        org.bukkit.Location at = new org.bukkit.Location(shape.world(), anchor.x() + x, anchor.y() + floor + 1, anchor.z() + z);
        return shape.world().generateTree(at, random, species);
    }

    /** Noise surface ({@link #organic}): the first block where the noise is below each threshold, the last block otherwise. */
    static Surface noisy(long seed, double scale, BlockData[] blocks, double[] thresholds, BlockData under) {
        return (x, z, depth) -> {
            if (depth > 0) {
                return under;
            }
            double n = organic(seed, x, z, scale);
            for (int i = 0; i < thresholds.length; i++) {
                if (n < thresholds[i]) {
                    return blocks[i];
                }
            }
            return blocks[blocks.length - 1];
        };
    }

    static BlockData basalt() {
        Orientable basalt = (Orientable) Material.BASALT.createBlockData();
        basalt.setAxis(Axis.Y);
        return basalt;
    }

    /** V extended up to the roof, so a lava fall whose source is above V is stopped too. */
    static DemoSite.Box stillVolume(DemoSite site) {
        DemoSite.Box volume = site.snapshotVolume();
        return new DemoSite.Box(volume.x1(), volume.y1(), volume.z1(), volume.x2(), ROOF - site.anchor().y(), volume.z2());
    }

    /** Settles everything a template must not have moving: lava falls, vine heads, and fire in the work zones. */
    static void settle(SiteShaping shape, DemoSite site) {
        stillLava(shape, stillVolume(site));
        matureVines(shape, ringVolume(site));
        putOutFires(shape, site);
    }

    static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
