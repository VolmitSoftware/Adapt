package art.arcane.adapt.gameplay.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;

/**
 * Terrain shaping for dressers and set builders. Every coordinate is relative to the anchor, like the site file, and
 * every random choice comes from the seeded {@link Random} this was made with, so a template build is reproducible.
 * The static planners ({@link #irregular}, {@link #scatter}, {@link #blendHeight}, {@link #noise}) touch no world and are
 * unit tested. Natural pads, paths, plants, trees, rock faces and lights are in {@link Nature}, buildings and props in
 * {@link BuildingKit}.
 */
public final class SiteShaping {
    /** How far above the anchor {@link #ground} starts looking when the site box gives no top. */
    public static final int SCAN_HEIGHT = 64;
    private final World world;
    private final DemoSite site;
    private final DemoSite.Cell anchor;
    private final Random random;
    private final long seed;
    private final int siteIndex;

    public SiteShaping(World world, DemoSite.Cell anchor, Random random) {
        this(world, null, -1, anchor, random);
    }

    private SiteShaping(World world, DemoSite site, int siteIndex, DemoSite.Cell anchor, Random random) {
        this.world = world;
        this.site = site;
        this.siteIndex = siteIndex;
        this.anchor = anchor;
        this.random = random;
        this.seed = random.nextLong();
    }

    /**
     * The shaping a dresser gets: anchored on the site, seeded per CONTRACT-STAGE 10.4. {@code siteIndex} is the site's
     * position in world.json {@code sites}, which keeps buildings and prop clusters unique per site.
     */
    public static SiteShaping forSite(World world, DemoSite site, int siteIndex) {
        return new SiteShaping(world, site, siteIndex, site.anchor(), new Random(DemoSites.dresserSeed(world.getSeed(), site.id())));
    }

    /** For a set builder: anchored at the set origin, with the caller's seed. */
    public static SiteShaping at(World world, int originX, int originY, int originZ, long seed) {
        return new SiteShaping(world, new DemoSite.Cell(originX, originY, originZ), new Random(seed));
    }

    /** The site's position in world.json {@code sites}; -1 for set builders. */
    public int siteIndex() {
        return siteIndex;
    }

    public World world() {
        return world;
    }

    /** Null for set builders. */
    public DemoSite site() {
        return site;
    }

    public DemoSite.Cell anchor() {
        return anchor;
    }

    public Random random() {
        return random;
    }

    /** A seed drawn once from the random, for the noise planners. */
    public long seed() {
        return seed;
    }

    /**
     * Settles the ground of V (grown by 2) so random ticks find nothing to change while a site is loaded: grass, podzol
     * and mycelium under a block that shades them become dirt, covered nylium becomes netherrack, and bare dirt that grass
     * could spread onto becomes coarse dirt. The template build runs with random ticks off; play does not. Returns blocks
     * changed.
     */
    public int settleCover() {
        DemoSite.Box volume = site.snapshotVolume().grow(2, 2, 2);
        int changed = 0;
        for (int x = volume.x1(); x <= volume.x2(); x++) {
            for (int z = volume.z1(); z <= volume.z2(); z++) {
                for (int y = volume.y1(); y <= volume.y2(); y++) {
                    Block block = block(x, y, z);
                    Material type = block.getType();
                    changed += settleGrowth(x, y, z, block, type);
                    type = block.getType();
                    boolean soil = type == Material.GRASS_BLOCK || type == Material.PODZOL || type == Material.MYCELIUM;
                    boolean nylium = type == Material.CRIMSON_NYLIUM || type == Material.WARPED_NYLIUM;
                    if (!soil && !nylium && type != Material.DIRT) {
                        continue;
                    }
                    Block above = block(x, y + 1, z);
                    BlockData over = above.getBlockData();
                    boolean shaded = above.getType().isOccluding() || over instanceof org.bukkit.block.data.type.Slab
                            || over instanceof org.bukkit.block.data.type.Stairs || above.getType() == Material.DIRT_PATH
                            || above.getType() == Material.FARMLAND || above.isLiquid()
                            || over instanceof Waterlogged logged && logged.isWaterlogged();
                    if (soil && shaded) {
                        block.setType(Material.DIRT, false);
                        changed++;
                    } else if (nylium && shaded) {
                        block.setType(Material.NETHERRACK, false);
                        changed++;
                    } else if (type == Material.DIRT && !shaded && !above.getType().isSolid() && grassNear(x, y, z)) {
                        block.setType(Material.COARSE_DIRT, false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /**
     * Plants that random ticks would grow into new blocks: kelp tips are set to their final age, sugar cane and cactus
     * shorter than three are topped up to three (where they stop growing), and saplings become bushes.
     */
    private int settleGrowth(int x, int y, int z, Block block, Material type) {
        if (type == Material.KELP && block.getBlockData() instanceof org.bukkit.block.data.Ageable age && age.getAge() < age.getMaximumAge()) {
            age.setAge(age.getMaximumAge());
            block.setBlockData(age, false);
            return 1;
        }
        if (Tag.SAPLINGS.isTagged(type)) {
            block.setType(Material.BUSH, false);
            return 1;
        }
        if ((type == Material.SUGAR_CANE || type == Material.CACTUS) && block(x, y - 1, z).getType() != type) {
            int height = 1;
            while (height < 4 && block(x, y + height, z).getType() == type) {
                height++;
            }
            int added = 0;
            for (int up = height; up < 3 && block(x, y + up, z).getType().isAir(); up++) {
                block(x, y + up, z).setType(type, false);
                added++;
            }
            return added;
        }
        return 0;
    }

    /** Whether grass could spread to this cell: a grass block within one column and three levels of it. */
    private boolean grassNear(int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -3; dy <= 1; dy++) {
                    if ((dx != 0 || dz != 0) && block(x + dx, y + dy, z + dz).getType() == Material.GRASS_BLOCK) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public Block block(int x, int y, int z) {
        return world.getBlockAt(anchor.x() + x, anchor.y() + y, anchor.z() + z);
    }

    public void set(int x, int y, int z, BlockData data) {
        block(x, y, z).setBlockData(data, false);
    }

    public void set(int x, int y, int z, Material material) {
        block(x, y, z).setType(material, false);
    }

    // ---- queries ----

    /** Relative y of the top ground block of a column: solid and not a tree, plant or fungus. Fluids are skipped. */
    public int ground(int x, int z) {
        int top = site == null ? SCAN_HEIGHT : site.box().y2() + DemoSite.SNAPSHOT_GROWTH_Y;
        int bottom = Math.max(world.getMinHeight() - anchor.y(), -SCAN_HEIGHT * 2);
        for (int y = top; y >= bottom; y--) {
            if (groundBlock(block(x, y, z))) {
                return y;
            }
        }
        return bottom;
    }

    /** Relative y of the top block of a column that is ground or fluid (the surface a boat or a camera sees). */
    public int surface(int x, int z) {
        int top = site == null ? SCAN_HEIGHT : site.box().y2() + DemoSite.SNAPSHOT_GROWTH_Y;
        int bottom = Math.max(world.getMinHeight() - anchor.y(), -SCAN_HEIGHT * 2);
        for (int y = top; y >= bottom; y--) {
            Block block = block(x, y, z);
            if (groundBlock(block) || block.isLiquid()) {
                return y;
            }
        }
        return bottom;
    }

    public static boolean groundBlock(Block block) {
        Material type = block.getType();
        return type.isSolid() && !vegetation(type) && !Tag.LOGS.isTagged(type) && !Tag.LEAVES.isTagged(type) && !Tag.WART_BLOCKS.isTagged(type);
    }

    public static boolean vegetation(Material type) {
        return Kinds.VEGETATION.contains(type) || Kinds.UNDERWATER_VEGETATION.contains(type) || Tag.FLOWERS.isTagged(type) || Tag.SAPLINGS.isTagged(type)
                || Tag.REPLACEABLE_BY_TREES.isTagged(type) || Tag.CROPS.isTagged(type) || Tag.CORAL_PLANTS.isTagged(type);
    }

    public static boolean lowPlant(Material type) {
        return Kinds.LOW_PLANTS.contains(type) || Tag.SMALL_FLOWERS.isTagged(type);
    }

    public static boolean ore(Material type) {
        return Tag.COAL_ORES.isTagged(type) || Tag.IRON_ORES.isTagged(type) || Tag.COPPER_ORES.isTagged(type) || Tag.GOLD_ORES.isTagged(type)
                || Tag.REDSTONE_ORES.isTagged(type) || Tag.LAPIS_ORES.isTagged(type) || Tag.DIAMOND_ORES.isTagged(type)
                || Tag.EMERALD_ORES.isTagged(type) || type == Material.NETHER_QUARTZ_ORE;
    }

    // ---- world operations ----

    /**
     * Terrain-following fill: in every column of the mask, sets the cells from {@code fromAboveGround} to
     * {@code toAboveGround} relative to that column's ground block (0 is the ground block, -1 the one under it, 1 the cell
     * above). With {@code onlyIntoAir} it never replaces anything but air and vegetation. Returns the cells set.
     */
    public int followFill(Mask mask, int fromAboveGround, int toAboveGround, Palette palette, boolean onlyIntoAir) {
        int set = 0;
        for (Point point : mask.points()) {
            int ground = ground(point.x(), point.z());
            for (int dy = fromAboveGround; dy <= toAboveGround; dy++) {
                Block block = block(point.x(), ground + dy, point.z());
                if (onlyIntoAir && !block.getType().isAir() && !vegetation(block.getType())) {
                    continue;
                }
                block.setBlockData(palette.pick(point.x(), point.z(), dy, random), false);
                set++;
            }
        }
        return set;
    }

    /** Removes trees, plants and fungi in a band of the rect (relative y, inclusive); water plants become water. */
    public int clearVegetation(DemoSite.Rect rect, int y1, int y2, boolean keepLowPlants) {
        int cleared = 0;
        BlockData air = Material.AIR.createBlockData();
        BlockData water = Material.WATER.createBlockData();
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = block(x, y, z);
                    Material type = block.getType();
                    boolean tree = Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type) || Tag.WART_BLOCKS.isTagged(type);
                    if (!tree && !vegetation(type) || keepLowPlants && lowPlant(type)) {
                        continue;
                    }
                    boolean wet = Kinds.UNDERWATER_VEGETATION.contains(type) || block.getBlockData() instanceof Waterlogged logged && logged.isWaterlogged();
                    block.setBlockData(wet ? water : air, false);
                    cleared++;
                }
            }
        }
        return cleared;
    }

    /** Grows a vanilla tree of the species on the ground of a column, making the soil grass first; false if it would not grow. */
    public boolean plantTree(int x, int z, TreeType species) {
        int ground = ground(x, z);
        Block soil = block(x, ground, z);
        if (!Kinds.SOIL.contains(soil.getType())) {
            soil.setType(Material.GRASS_BLOCK, false);
        }
        for (int dy = 1; dy <= 2; dy++) {
            Block above = block(x, ground + dy, z);
            if (vegetation(above.getType())) {
                above.setType(Material.AIR, false);
            }
        }
        Location at = new Location(world, anchor.x() + x, anchor.y() + ground + 1, anchor.z() + z);
        return world.generateTree(at, random, species);
    }

    /** Replaces ore in a relative box with host rock (deepslate ores with deepslate, Nether ores with netherrack). */
    public int replaceOres(DemoSite.Box box, BlockData host) {
        int replaced = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int y = box.y1(); y <= box.y2(); y++) {
                for (int z = box.z1(); z <= box.z2(); z++) {
                    Block block = block(x, y, z);
                    Material type = block.getType();
                    if (!ore(type)) {
                        continue;
                    }
                    String key = type.getKey().getKey();
                    if (key.startsWith("deepslate_")) {
                        block.setType(Material.DEEPSLATE, false);
                    } else if (key.startsWith("nether_")) {
                        block.setType(Material.NETHERRACK, false);
                    } else {
                        block.setBlockData(host, false);
                    }
                    replaced++;
                }
            }
        }
        return replaced;
    }

    /**
     * A fence ring on the border of a rect, one block above each column's ground, posts connected along the ring. A gate
     * of {@code gate} material (or none when null) goes in the middle of the south side. Returns the cells set.
     */
    public int fence(DemoSite.Rect rect, Material fence, Material gate) {
        List<Point> ring = ring(rect);
        int gateX = (rect.x1() + rect.x2()) / 2;
        for (Point point : ring) {
            int y = ground(point.x(), point.z()) + 1;
            clearVegetation(new DemoSite.Rect(point.x(), point.z(), point.x(), point.z()), y, y + 1, false);
            if (gate != null && point.z() == rect.z2() && point.x() == gateX) {
                BlockData data = gate.createBlockData();
                if (data instanceof org.bukkit.block.data.Directional directional) {
                    directional.setFacing(BlockFace.SOUTH);
                }
                block(point.x(), y, point.z()).setBlockData(data, false);
                continue;
            }
            MultipleFacing data = (MultipleFacing) fence.createBlockData();
            boolean horizontal = point.z() == rect.z1() || point.z() == rect.z2();
            boolean vertical = point.x() == rect.x1() || point.x() == rect.x2();
            data.setFace(BlockFace.WEST, horizontal && point.x() > rect.x1());
            data.setFace(BlockFace.EAST, horizontal && point.x() < rect.x2());
            data.setFace(BlockFace.NORTH, vertical && point.z() > rect.z1());
            data.setFace(BlockFace.SOUTH, vertical && point.z() < rect.z2());
            block(point.x(), y, point.z()).setBlockData(data, false);
        }
        return ring.size();
    }

    /** Block kinds, in a holder so the planners can run without a server. */
    private static final class Kinds {
        private static final Set<Material> LOW_PLANTS = Set.of(Material.SHORT_GRASS, Material.FERN, Material.SHORT_DRY_GRASS,
                Material.LEAF_LITTER, Material.WILDFLOWERS, Material.PINK_PETALS, Material.MOSS_CARPET);
        private static final Set<Material> VEGETATION = Set.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.LARGE_FERN,
                Material.DEAD_BUSH, Material.BUSH, Material.FIREFLY_BUSH, Material.LEAF_LITTER, Material.SHORT_DRY_GRASS, Material.TALL_DRY_GRASS,
                Material.WILDFLOWERS, Material.PINK_PETALS, Material.VINE, Material.GLOW_LICHEN, Material.SWEET_BERRY_BUSH, Material.SUGAR_CANE,
                Material.BAMBOO, Material.BAMBOO_SAPLING, Material.CACTUS, Material.COCOA, Material.BEE_NEST, Material.MUSHROOM_STEM,
                Material.RED_MUSHROOM_BLOCK, Material.BROWN_MUSHROOM_BLOCK, Material.BROWN_MUSHROOM, Material.RED_MUSHROOM, Material.SHROOMLIGHT,
                Material.WEEPING_VINES, Material.WEEPING_VINES_PLANT, Material.TWISTING_VINES, Material.TWISTING_VINES_PLANT,
                Material.CRIMSON_ROOTS, Material.WARPED_ROOTS, Material.NETHER_SPROUTS, Material.CRIMSON_FUNGUS, Material.WARPED_FUNGUS,
                Material.MOSS_CARPET, Material.PALE_MOSS_CARPET, Material.PALE_HANGING_MOSS, Material.HANGING_ROOTS, Material.LILY_PAD,
                Material.PUMPKIN, Material.MELON);
        private static final Set<Material> UNDERWATER_VEGETATION = Set.of(Material.KELP, Material.KELP_PLANT, Material.SEAGRASS,
                Material.TALL_SEAGRASS, Material.SEA_PICKLE);
        private static final Set<Material> SOIL = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.PODZOL,
                Material.ROOTED_DIRT, Material.MYCELIUM, Material.MOSS_BLOCK, Material.MUD, Material.MUDDY_MANGROVE_ROOTS, Material.DIRT_PATH,
                Material.FARMLAND);
    }

    // ---- planners (no world) ----

    /** One column of a mask or a scatter, anchor-relative. */
    public record Point(int x, int z) {
    }

    /** Picks block data per cell of a fill; dy is the offset from the column's ground. */
    @FunctionalInterface
    public interface Palette {
        BlockData pick(int x, int z, int dy, Random random);

        static Palette of(BlockData data) {
            return (x, z, dy, random) -> data;
        }
    }

    /** A set of columns inside a bounding rect. */
    public static final class Mask {
        private final DemoSite.Rect bounds;
        private final boolean[] cells;

        public Mask(DemoSite.Rect bounds) {
            this.bounds = bounds;
            this.cells = new boolean[bounds.width() * bounds.depth()];
        }

        public static Mask of(DemoSite.Rect rect) {
            Mask mask = new Mask(rect);
            java.util.Arrays.fill(mask.cells, true);
            return mask;
        }

        public DemoSite.Rect bounds() {
            return bounds;
        }

        public boolean contains(int x, int z) {
            return bounds.contains(x, z) && cells[(z - bounds.z1()) * bounds.width() + (x - bounds.x1())];
        }

        public void put(int x, int z, boolean value) {
            if (bounds.contains(x, z)) {
                cells[(z - bounds.z1()) * bounds.width() + (x - bounds.x1())] = value;
            }
        }

        /** Takes out every column of the rect. */
        public Mask minus(DemoSite.Rect rect) {
            for (int x = rect.x1(); x <= rect.x2(); x++) {
                for (int z = rect.z1(); z <= rect.z2(); z++) {
                    put(x, z, false);
                }
            }
            return this;
        }

        public int count() {
            int count = 0;
            for (boolean cell : cells) {
                if (cell) {
                    count++;
                }
            }
            return count;
        }

        /** Every column in the mask, z then x ascending. */
        public List<Point> points() {
            List<Point> points = new ArrayList<>();
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                for (int x = bounds.x1(); x <= bounds.x2(); x++) {
                    if (contains(x, z)) {
                        points.add(new Point(x, z));
                    }
                }
            }
            return points;
        }
    }

    /**
     * The rect with each side pushed in by 0 to {@code inset} cells along a smooth seeded wave of roughly
     * {@code wavelength} cells, so a bed, a clearing or a gravel apron gets a natural edge. The rect shrunk by
     * {@code inset} is always fully inside.
     */
    public static Mask irregular(DemoSite.Rect rect, int inset, int wavelength, long seed) {
        Mask mask = new Mask(rect);
        double scale = Math.max(1, wavelength);
        for (int z = rect.z1(); z <= rect.z2(); z++) {
            int west = (int) Math.round(noise(seed, 0.5, z / scale) * inset);
            int east = (int) Math.round(noise(seed, 1.5, z / scale) * inset);
            for (int x = rect.x1(); x <= rect.x2(); x++) {
                int north = (int) Math.round(noise(seed, 2.5, x / scale) * inset);
                int south = (int) Math.round(noise(seed, 3.5, x / scale) * inset);
                boolean inside = x >= rect.x1() + west && x <= rect.x2() - east && z >= rect.z1() + north && z <= rect.z2() - south;
                mask.put(x, z, inside);
            }
        }
        return mask;
    }

    /**
     * Up to {@code count} columns of the mask, each at least {@code minSpacing} from the others (Euclidean), drawn by dart
     * throwing from the random. The same mask and random state always give the same points.
     */
    public static List<Point> scatter(Mask area, int count, double minSpacing, Random random) {
        List<Point> candidates = area.points();
        List<Point> chosen = new ArrayList<>();
        if (candidates.isEmpty() || count <= 0) {
            return chosen;
        }
        double spacing = minSpacing * minSpacing;
        int attempts = count * 30;
        for (int attempt = 0; attempt < attempts && chosen.size() < count; attempt++) {
            Point candidate = candidates.get(random.nextInt(candidates.size()));
            boolean free = true;
            for (Point other : chosen) {
                double dx = other.x() - candidate.x();
                double dz = other.z() - candidate.z();
                if (dx * dx + dz * dz < spacing) {
                    free = false;
                    break;
                }
            }
            if (free) {
                chosen.add(candidate);
            }
        }
        return chosen;
    }

    /** Height at {@code distance} outside a pad: the target at 0, the natural ground from {@code edge} on, linear between. */
    public static int blendHeight(int natural, int target, int distance, int edge) {
        if (distance <= 0) {
            return target;
        }
        if (distance >= edge) {
            return natural;
        }
        double t = distance / (double) edge;
        return (int) Math.round(target + (natural - target) * t);
    }

    /** Smooth value noise in [0, 1): lattice values from a hash of the seed, smoothstep between them. */
    public static double noise(long seed, double x, double z) {
        int x0 = (int) Math.floor(x);
        int z0 = (int) Math.floor(z);
        double fx = smooth(x - x0);
        double fz = smooth(z - z0);
        double a = lattice(seed, x0, z0);
        double b = lattice(seed, x0 + 1, z0);
        double c = lattice(seed, x0, z0 + 1);
        double d = lattice(seed, x0 + 1, z0 + 1);
        double top = a + (b - a) * fx;
        double bottom = c + (d - c) * fx;
        return Math.min(Math.nextDown(1.0), top + (bottom - top) * fz);
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lattice(long seed, int x, int z) {
        long hash = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        hash = (hash ^ (hash >>> 30)) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ (hash >>> 27)) * 0x94D049BB133111EBL;
        hash ^= hash >>> 31;
        return (hash >>> 11) * 0x1.0p-53;
    }

    /** The border columns of a rect, clockwise from the north-west corner, each once. */
    public static List<Point> ring(DemoSite.Rect rect) {
        List<Point> ring = new ArrayList<>();
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            ring.add(new Point(x, rect.z1()));
        }
        for (int z = rect.z1() + 1; z <= rect.z2(); z++) {
            ring.add(new Point(rect.x2(), z));
        }
        if (rect.z2() > rect.z1()) {
            for (int x = rect.x2() - 1; x >= rect.x1(); x--) {
                ring.add(new Point(x, rect.z2()));
            }
        }
        if (rect.x2() > rect.x1()) {
            for (int z = rect.z2() - 1; z > rect.z1(); z--) {
                ring.add(new Point(rect.x1(), z));
            }
        }
        return ring;
    }
}
