package art.arcane.adapt.gameplay.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Leaves;

/**
 * Natural terrain work for dressers and set builders: organic pads, meandering paths, drifts of plants, varied trees,
 * rock faces, rough cave and Nether walls, and lights. Coordinates are anchor-relative through {@link SiteShaping}; the
 * shapes come from {@link NaturalPlan} and every choice from the shaping's seed.
 */
public final class Nature {
    private static final BlockData AIR = Material.AIR.createBlockData();
    private static final Set<Material> TRODDEN = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.PODZOL,
            Material.MYCELIUM, Material.ROOTED_DIRT, Material.DIRT_PATH);
    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};

    private final SiteShaping shape;
    private final long seed;

    public Nature(SiteShaping shape) {
        this.shape = shape;
        this.seed = shape.seed() ^ 0x4E415455L;
    }

    public SiteShaping shape() {
        return shape;
    }

    // ---- covers ----

    /** The ground block for a column cell: depth 0 is the top; worn is 0, 1 (light) or 2 (heavy) from {@link NaturalPlan#worn}. */
    @FunctionalInterface
    public interface Cover {
        BlockData pick(int x, int z, int depth, int worn);

        static Cover of(Material top, Material light, Material heavy, Material subsoil, Material deep) {
            BlockData[] tops = {top.createBlockData(), light.createBlockData(), heavy.createBlockData()};
            BlockData under = subsoil.createBlockData();
            BlockData rock = deep.createBlockData();
            return (x, z, depth, worn) -> depth == 0 ? tops[Math.max(0, Math.min(2, worn))] : depth > 3 ? rock : under;
        }

        static Cover grassland() {
            return of(Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.DIRT, Material.DIRT, Material.STONE);
        }

        static Cover woodland() {
            return of(Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.PODZOL, Material.DIRT, Material.STONE);
        }

        static Cover netherrack() {
            return of(Material.NETHERRACK, Material.NETHERRACK, Material.GRAVEL, Material.NETHERRACK, Material.NETHERRACK);
        }

        /** The cover a biome's ground has, by biome key ({@code minecraft:plains}). */
        static Cover forBiome(String key) {
            String name = key.substring(key.indexOf(':') + 1);
            if (name.contains("desert")) {
                return of(Material.SAND, Material.SAND, Material.SANDSTONE, Material.SAND, Material.SANDSTONE);
            }
            if (name.contains("badlands")) {
                return of(Material.RED_SAND, Material.RED_SAND, Material.TERRACOTTA, Material.RED_SAND, Material.TERRACOTTA);
            }
            if (name.equals("beach") || name.equals("snowy_beach")) {
                return of(Material.SAND, Material.SAND, Material.GRAVEL, Material.SAND, Material.SANDSTONE);
            }
            if (name.contains("stony") || name.contains("gravelly")) {
                return of(Material.GRAVEL, Material.GRAVEL, Material.STONE, Material.GRAVEL, Material.STONE);
            }
            if (name.contains("swamp")) {
                return of(Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.MUD, Material.DIRT, Material.STONE);
            }
            if (name.contains("taiga") || name.contains("forest") || name.contains("grove") || name.contains("jungle")) {
                return woodland();
            }
            if (name.equals("crimson_forest")) {
                return of(Material.CRIMSON_NYLIUM, Material.NETHERRACK, Material.NETHERRACK, Material.NETHERRACK, Material.NETHERRACK);
            }
            if (name.equals("warped_forest")) {
                return of(Material.WARPED_NYLIUM, Material.NETHERRACK, Material.NETHERRACK, Material.NETHERRACK, Material.NETHERRACK);
            }
            if (name.equals("soul_sand_valley")) {
                return of(Material.SOUL_SOIL, Material.SOUL_SAND, Material.SOUL_SOIL, Material.SOUL_SOIL, Material.NETHERRACK);
            }
            if (name.equals("basalt_deltas")) {
                return of(Material.BASALT, Material.BLACKSTONE, Material.BASALT, Material.BLACKSTONE, Material.BASALT);
            }
            if (name.equals("nether_wastes")) {
                return netherrack();
            }
            return grassland();
        }
    }

    /** The biome cover at a relative cell. */
    public Cover biomeCover(int x, int y, int z) {
        return Cover.forBiome(biomeKey(x, y, z));
    }

    public String biomeKey(int x, int y, int z) {
        DemoSite.Cell anchor = shape.anchor();
        org.bukkit.block.Biome biome = shape.world().getBiome(anchor.x() + x, anchor.y() + y, anchor.z() + z);
        return biome.getKey().toString();
    }

    private boolean nether() {
        return shape.world().getEnvironment() != World.Environment.NORMAL;
    }

    /**
     * Relative y of a column's floor between {@code top} and {@code bottom}: the highest ground block with open space
     * above. {@code top + 1} when the whole range is solid (a wall), {@code bottom - 1} when it is all open.
     */
    public int floor(int x, int z, int top, int bottom) {
        boolean open = !SiteShaping.groundBlock(shape.block(x, top + 1, z));
        boolean solid = true;
        for (int y = top; y >= bottom; y--) {
            boolean ground = SiteShaping.groundBlock(shape.block(x, y, z));
            if (ground && open) {
                return y;
            }
            solid &= ground;
            open = !ground;
        }
        return solid ? top + 1 : bottom - 1;
    }

    // ---- pads ----

    /** {@link #pad(DemoSite.Rect, int, int, int, Cover, double, BiPredicate)} on every column, cover by biome. */
    public int pad(DemoSite.Rect core, int y, int clear, int reach, double relief) {
        return pad(core, y, clear, reach, null, relief, (x, z) -> true);
    }

    /**
     * An organic pad. The core rect is levelled with its top block at {@code y - 1} and open to {@code y + clear - 1}
     * (overworld: to two above the old ground; trees are left to the caller). Around it the ground eases back to the
     * natural height out to a noise-shaped outline up to {@code reach} columns away ({@link NaturalPlan#blend}), with
     * micro-relief of up to a block ({@code relief} 0 to 1) outside the core. The top is the unworn cover (by biome when
     * null): bare ground comes only from use, through {@link #path} and {@link #trample}. In the Nether a column whose
     * floor stands above the headroom is a wall and stays; {@code blend} can keep any outside column untouched. Returns
     * blocks changed.
     */
    public int pad(DemoSite.Rect core, int y, int clear, int reach, Cover cover, double relief, BiPredicate<Integer, Integer> blend) {
        boolean nether = nether();
        int changed = 0;
        DemoSite.Rect bounds = core.grow(Math.max(0, reach));
        for (int x = bounds.x1(); x <= bounds.x2(); x++) {
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                boolean inside = core.contains(x, z);
                double t = NaturalPlan.blend(core, x, z, reach, seed);
                if (t >= 1.0 || !inside && !blend.test(x, z)) {
                    continue;
                }
                int natural = nether ? floor(x, z, y + clear - 1, y - 14) : shape.ground(x, z);
                if (!inside && nether && natural > y + clear - 1) {
                    continue;
                }
                int target = NaturalPlan.padHeight(natural, y - 1, t, NaturalPlan.relief(seed, core, x, z, relief));
                if (!inside && target == natural) {
                    continue;
                }
                Cover ground = cover != null ? cover : biomeCover(x, target, z);
                int cutTop = nether ? inside ? y + clear - 1 : natural + 1 : Math.max(natural, target) + 2;
                for (int dy = target + 1; dy <= cutTop; dy++) {
                    Block block = shape.block(x, dy, z);
                    Material type = block.getType();
                    boolean tree = Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type);
                    if (!type.isAir() && (nether || !block.isLiquid() && !tree)) {
                        block.setBlockData(AIR, false);
                        changed++;
                    }
                }
                for (int dy = natural + 1; dy < target; dy++) {
                    shape.set(x, dy, z, ground.pick(x, z, target - dy, 0));
                    changed++;
                }
                shape.set(x, target, z, ground.pick(x, z, 0, 0));
                changed++;
            }
        }
        return changed;
    }

    /**
     * Ground worn bare by standing and turning at one spot: a doorway, a gate, a chopping block, a work face. The wear is
     * heaviest at {@code at}, falls off to nothing at about {@code radius} columns ({@link NaturalPlan#trampleWear}) along
     * a noisy rim, and treads like a path. Returns the columns worn.
     */
    public int trample(SiteShaping.Point at, double radius) {
        long trampleSeed = seed ^ (at.hashCode() * 0xC2B2AE3D27D4EB4FL);
        int reach = (int) Math.ceil(radius) + 1;
        int worn = 0;
        for (int x = at.x() - reach; x <= at.x() + reach; x++) {
            for (int z = at.z() - reach; z <= at.z() + reach; z++) {
                double rim = radius * (0.7 + 0.6 * SiteShaping.noise(trampleSeed, x / 2.3 + 0.5, z / 2.3 + 0.5));
                double wear = NaturalPlan.trampleWear(Math.hypot(x - at.x(), z - at.z()), rim);
                if (wear < 0.15) {
                    continue;
                }
                tread(x, z, wear);
                worn++;
            }
        }
        return worn;
    }

    // ---- paths ----

    /**
     * A worn path through the waypoints: the spine meanders up to {@code amplitude} columns off the straight legs, the
     * wear is heaviest on the spine, falls off across about {@code halfWidth} and fades out over {@code fade} columns at
     * both ends. Heavy wear makes dirt path on soil (the cover's heavy top elsewhere), light wear coarse ground, the
     * faintest wear only takes the plants off. Only soil and cover tops change. Returns the spine.
     */
    public List<SiteShaping.Point> path(List<SiteShaping.Point> waypoints, double halfWidth, double amplitude, double fade) {
        long pathSeed = seed ^ (waypoints.hashCode() * 0x9E3779B97F4A7C15L);
        List<SiteShaping.Point> spine = NaturalPlan.meander(waypoints, amplitude, 9.0, pathSeed);
        double[] along = new double[spine.size()];
        for (int index = 1; index < spine.size(); index++) {
            SiteShaping.Point a = spine.get(index - 1);
            SiteShaping.Point b = spine.get(index);
            along[index] = along[index - 1] + Math.hypot(b.x() - a.x(), b.z() - a.z());
        }
        double length = along.length == 0 ? 0 : along[along.length - 1];
        int reach = (int) Math.ceil(halfWidth) + 2;
        int x1 = Integer.MAX_VALUE;
        int z1 = Integer.MAX_VALUE;
        int x2 = Integer.MIN_VALUE;
        int z2 = Integer.MIN_VALUE;
        for (SiteShaping.Point point : spine) {
            x1 = Math.min(x1, point.x());
            z1 = Math.min(z1, point.z());
            x2 = Math.max(x2, point.x());
            z2 = Math.max(z2, point.z());
        }
        for (int x = x1 - reach; x <= x2 + reach; x++) {
            for (int z = z1 - reach; z <= z2 + reach; z++) {
                double best = Double.MAX_VALUE;
                int nearest = 0;
                for (int index = 0; index < spine.size(); index++) {
                    double distance = Math.hypot(spine.get(index).x() - x, spine.get(index).z() - z);
                    if (distance < best) {
                        best = distance;
                        nearest = index;
                    }
                }
                double width = halfWidth * (0.75 + 0.5 * SiteShaping.noise(pathSeed, x / 6.0 + 0.5, z / 6.0 + 0.5));
                double wear = NaturalPlan.pathWear(best, width, along[nearest], length, fade)
                        * (0.75 + 0.5 * SiteShaping.noise(pathSeed ^ 0x7EADL, x / 2.7 + 0.5, z / 2.7 + 0.5));
                if (wear < 0.15) {
                    continue;
                }
                tread(x, z, wear);
            }
        }
        return spine;
    }

    private void tread(int x, int z, double wear) {
        int ground = shape.ground(x, z);
        Block top = shape.block(x, ground, z);
        Block above = shape.block(x, ground + 1, z);
        if (!above.getType().isAir() && !SiteShaping.vegetation(above.getType())) {
            return;
        }
        Material type = top.getType();
        BlockData coverTop = biomeCover(x, ground, z).pick(x, z, 0, 0);
        boolean soil = TRODDEN.contains(type);
        if (!soil && type != coverTop.getMaterial()) {
            return;
        }
        clearPlant(x, ground + 1, z);
        if (wear >= 0.6) {
            top.setBlockData(soil ? Material.DIRT_PATH.createBlockData() : biomeCover(x, ground, z).pick(x, z, 0, 2), false);
        } else if (wear >= 0.45 && type != Material.DIRT_PATH) {
            top.setBlockData(soil ? Material.COARSE_DIRT.createBlockData() : biomeCover(x, ground, z).pick(x, z, 0, 1), false);
        }
    }

    private void clearPlant(int x, int y, int z) {
        Block block = shape.block(x, y, z);
        if (!SiteShaping.vegetation(block.getType())) {
            return;
        }
        if (block.getBlockData() instanceof Bisected) {
            Block upper = shape.block(x, y + 1, z);
            if (upper.getType() == block.getType()) {
                upper.setBlockData(AIR, false);
            }
        }
        block.setBlockData(AIR, false);
    }

    // ---- plants ----

    /** Weighted plants for a biome's ground; two-block plants are placed as both halves. */
    public record Flora(List<Material> plants, List<Integer> weights) {
        public Material pick(double roll) {
            int total = 0;
            for (int weight : weights) {
                total += weight;
            }
            double target = roll * total;
            for (int index = 0; index < plants.size(); index++) {
                target -= weights.get(index);
                if (target < 0) {
                    return plants.get(index);
                }
            }
            return plants.getLast();
        }

        static Flora of(Object... pairs) {
            List<Material> plants = new ArrayList<>();
            List<Integer> weights = new ArrayList<>();
            for (int index = 0; index < pairs.length; index += 2) {
                plants.add((Material) pairs[index]);
                weights.add((Integer) pairs[index + 1]);
            }
            return new Flora(List.copyOf(plants), List.copyOf(weights));
        }

        /** The plants a biome grows on open ground, by biome key; empty for bare biomes. */
        public static Flora forBiome(String key) {
            String name = key.substring(key.indexOf(':') + 1);
            return switch (name) {
                case "flower_forest" -> of(Material.SHORT_GRASS, 30, Material.ALLIUM, 6, Material.LILY_OF_THE_VALLEY, 6, Material.RED_TULIP, 4,
                        Material.ORANGE_TULIP, 4, Material.WHITE_TULIP, 4, Material.PINK_TULIP, 4, Material.OXEYE_DAISY, 6, Material.CORNFLOWER, 6,
                        Material.DANDELION, 5, Material.POPPY, 5, Material.LILAC, 2, Material.ROSE_BUSH, 2, Material.PEONY, 2);
                case "birch_forest", "old_growth_birch_forest" -> of(Material.SHORT_GRASS, 50, Material.WILDFLOWERS, 16, Material.FERN, 8,
                        Material.BUSH, 5, Material.LILY_OF_THE_VALLEY, 3, Material.TALL_GRASS, 4);
                case "forest", "dark_forest" -> of(Material.SHORT_GRASS, 50, Material.FERN, 12, Material.LEAF_LITTER, 12, Material.BUSH, 8,
                        Material.LARGE_FERN, 3, Material.BROWN_MUSHROOM, 2);
                case "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "snowy_taiga" -> of(Material.FERN, 40, Material.LARGE_FERN, 10,
                        Material.SHORT_GRASS, 25, Material.SWEET_BERRY_BUSH, 4, Material.BROWN_MUSHROOM, 3);
                case "savanna", "savanna_plateau", "windswept_savanna" -> of(Material.SHORT_GRASS, 60, Material.TALL_GRASS, 20);
                case "swamp", "mangrove_swamp" -> of(Material.SHORT_GRASS, 50, Material.FERN, 10, Material.BLUE_ORCHID, 6);
                case "desert", "badlands", "wooded_badlands", "eroded_badlands" -> of(Material.SHORT_DRY_GRASS, 50, Material.DEAD_BUSH, 30,
                        Material.TALL_DRY_GRASS, 20);
                case "meadow" -> of(Material.SHORT_GRASS, 45, Material.TALL_GRASS, 10, Material.DANDELION, 6, Material.OXEYE_DAISY, 6,
                        Material.CORNFLOWER, 6, Material.ALLIUM, 4, Material.AZURE_BLUET, 6);
                case "sunflower_plains" -> of(Material.SHORT_GRASS, 70, Material.TALL_GRASS, 8, Material.DANDELION, 5, Material.POPPY, 4,
                        Material.OXEYE_DAISY, 3, Material.AZURE_BLUET, 3, Material.SUNFLOWER, 2);
                case "plains", "river" -> of(Material.SHORT_GRASS, 70, Material.TALL_GRASS, 8, Material.DANDELION, 5, Material.POPPY, 4,
                        Material.OXEYE_DAISY, 4, Material.AZURE_BLUET, 4, Material.CORNFLOWER, 3);
                case "crimson_forest" -> of(Material.CRIMSON_ROOTS, 60, Material.CRIMSON_FUNGUS, 15, Material.NETHER_SPROUTS, 4);
                case "warped_forest" -> of(Material.WARPED_ROOTS, 50, Material.NETHER_SPROUTS, 30, Material.WARPED_FUNGUS, 10);
                default -> new Flora(List.of(), List.of());
            };
        }
    }

    /**
     * Plants in drifts over the area ({@link NaturalPlan#drift}): about {@code density} of the columns at the clumps'
     * mean, the plant picked from the flora (the column's biome when null), placed only where it can stand and on open
     * ground. Ignores the contours. Returns plants placed.
     */
    public int flora(SiteShaping.Mask area, double density, double clump, Flora flora) {
        int placed = 0;
        Random random = new Random(seed ^ 0xF10AL ^ area.bounds().hashCode());
        for (SiteShaping.Point point : NaturalPlan.drift(area, density, clump, seed ^ area.bounds().hashCode())) {
            int ground = shape.ground(point.x(), point.z());
            Block above = shape.block(point.x(), ground + 1, point.z());
            if (!above.getType().isAir()) {
                continue;
            }
            Flora table = flora != null ? flora : Flora.forBiome(biomeKey(point.x(), ground + 1, point.z()));
            if (table.plants().isEmpty()) {
                continue;
            }
            Material plant = table.pick(random.nextDouble());
            BlockData data = plant.createBlockData();
            if (!data.isSupported(above)) {
                continue;
            }
            if (data instanceof Bisected) {
                Block upper = shape.block(point.x(), ground + 2, point.z());
                if (!upper.getType().isAir()) {
                    continue;
                }
                above.setBlockData(plant.createBlockData("[half=lower]"), false);
                upper.setBlockData(plant.createBlockData("[half=upper]"), false);
            } else {
                above.setBlockData(data, false);
            }
            placed++;
        }
        return placed;
    }

    // ---- trees ----

    /** Tree species with the vanilla shapes they grow in, weighted, and the wood a bush of them uses. */
    public enum Species {
        OAK(Material.OAK_LOG, Material.OAK_LEAVES, new TreeType[] {TreeType.TREE, TreeType.BIG_TREE}, new int[] {7, 2}, 0.15),
        BIRCH(Material.BIRCH_LOG, Material.BIRCH_LEAVES, new TreeType[] {TreeType.BIRCH, TreeType.TALL_BIRCH}, new int[] {7, 3}, 0.05),
        SPRUCE(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, new TreeType[] {TreeType.REDWOOD, TreeType.TALL_REDWOOD}, new int[] {6, 4}, 0.1),
        DARK_OAK(Material.DARK_OAK_LOG, Material.DARK_OAK_LEAVES, new TreeType[] {TreeType.DARK_OAK, TreeType.TREE}, new int[] {3, 1}, 0.1),
        ACACIA(Material.ACACIA_LOG, Material.ACACIA_LEAVES, new TreeType[] {TreeType.ACACIA}, new int[] {1}, 0.2),
        JUNGLE(Material.JUNGLE_LOG, Material.JUNGLE_LEAVES, new TreeType[] {TreeType.SMALL_JUNGLE, TreeType.COCOA_TREE}, new int[] {3, 1}, 0.3),
        CHERRY(Material.CHERRY_LOG, Material.CHERRY_LEAVES, new TreeType[] {TreeType.CHERRY}, new int[] {1}, 0.05),
        AZALEA(Material.OAK_LOG, Material.AZALEA_LEAVES, new TreeType[] {TreeType.AZALEA}, new int[] {1}, 0.2),
        SWAMP(Material.OAK_LOG, Material.OAK_LEAVES, new TreeType[] {TreeType.SWAMP}, new int[] {1}, 0.1);

        private final Material log;
        private final Material leaves;
        private final TreeType[] shapes;
        private final int[] weights;
        private final double bushes;

        Species(Material log, Material leaves, TreeType[] shapes, int[] weights, double bushes) {
            this.log = log;
            this.leaves = leaves;
            this.shapes = shapes;
            this.weights = weights;
            this.bushes = bushes;
        }

        TreeType shape(double roll) {
            int total = 0;
            for (int weight : weights) {
                total += weight;
            }
            double target = roll * total;
            for (int index = 0; index < shapes.length; index++) {
                target -= weights[index];
                if (target < 0) {
                    return shapes[index];
                }
            }
            return shapes[shapes.length - 1];
        }
    }

    /**
     * Up to {@code count} trees in groves over the area ({@link NaturalPlan#groves}), at least {@code spacing} apart.
     * Each spot takes a species from the list in turn order of a seeded roll, grows one of that species' vanilla shapes,
     * and now and then a low bush of its wood and leaves instead, so no two neighbours read as the same tree. Returns
     * trees and bushes placed.
     */
    public int trees(SiteShaping.Mask area, int count, double spacing, List<Species> species) {
        Random random = new Random(seed ^ 0x7EE5L ^ area.bounds().hashCode());
        int planted = 0;
        for (SiteShaping.Point point : NaturalPlan.groves(area, count, spacing, seed ^ area.bounds().hashCode())) {
            Species kind = species.get(random.nextInt(species.size()));
            if (random.nextDouble() < kind.bushes) {
                bush(point.x(), point.z(), kind, random);
                planted++;
                continue;
            }
            if (shape.plantTree(point.x(), point.z(), kind.shape(random.nextDouble())) || shape.plantTree(point.x(), point.z(), kind.shapes[0])) {
                planted++;
            }
        }
        return planted;
    }

    /** A low bush: one log on the ground under a lumpy ball of persistent leaves. */
    public void bush(int x, int z, Species kind, Random random) {
        int ground = shape.ground(x, z);
        clearPlant(x, ground + 1, z);
        shape.set(x, ground + 1, z, kind.log.createBlockData());
        Leaves leaves = (Leaves) kind.leaves.createBlockData();
        leaves.setPersistent(true);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 1; dy <= 2; dy++) {
                    boolean corner = Math.abs(dx) + Math.abs(dz) == 2;
                    if (dx == 0 && dz == 0 && dy == 1 || corner && (dy == 2 || random.nextDouble() < 0.5)) {
                        continue;
                    }
                    Block block = shape.block(x + dx, ground + dy, z + dz);
                    if (block.getType().isAir() || SiteShaping.vegetation(block.getType())) {
                        block.setBlockData(leaves, false);
                    }
                }
            }
        }
    }

    // ---- rock ----

    /**
     * Carves a natural rock face into a hill ({@link NaturalPlan.Face}, facing south): in front of the jittered face the
     * cells open to air, the three cells behind it become rock picked by stratum from {@code strata}, with {@code ore}
     * along the seam at {@code seamY}. A talus of {@code talus} blocks heaps at the foot, and the top gets the biome
     * cover and plants. Returns blocks changed.
     */
    public int rockFace(NaturalPlan.Face face, List<BlockData> strata, BlockData ore, double seamY, List<BlockData> talus) {
        int changed = 0;
        int clearTo = face.faceZ() + face.jitter() + face.overhang() + 3;
        for (int x = face.x1(); x <= face.x2(); x++) {
            for (int y = face.y1(); y <= face.y2(); y++) {
                int front = NaturalPlan.faceZ(face, x, y);
                for (int z = front + 1; z <= clearTo; z++) {
                    Block block = shape.block(x, y, z);
                    if (!block.getType().isAir()) {
                        block.setBlockData(AIR, false);
                        changed++;
                    }
                }
                for (int z = front - 2; z <= front; z++) {
                    boolean seam = ore != null && NaturalPlan.seam(face.seed(), x, y, seamY, 1.6);
                    shape.set(x, y, z, seam ? ore : strata.get(NaturalPlan.stratum(face.seed(), x, y, strata.size(), 2.4)));
                    changed++;
                }
            }
            int topFront = NaturalPlan.faceZ(face, x, face.y2());
            Cover cover = biomeCover(x, face.y2(), topFront);
            for (int z = topFront - 3; z <= topFront; z++) {
                if (SiteShaping.groundBlock(shape.block(x, face.y2() + 1, z))) {
                    continue;
                }
                shape.set(x, face.y2(), z, cover.pick(x, z, 0, 0));
                shape.set(x, face.y2() - 1, z, cover.pick(x, z, 1, 0));
                changed += 2;
            }
            int footFront = NaturalPlan.faceZ(face, x, face.y1());
            for (int distance = 1; distance <= 4; distance++) {
                int height = NaturalPlan.talus(face.seed(), x, distance);
                for (int dy = 0; dy < height; dy++) {
                    BlockData piece = talus.get((int) (NaturalPlan.hash(face.seed(), x * 31 + dy, distance) * talus.size()));
                    shape.set(x, face.y1() + dy, footFront + distance, piece);
                    changed++;
                }
            }
        }
        SiteShaping.Mask top = new SiteShaping.Mask(new DemoSite.Rect(face.x1(), face.faceZ() - 4, face.x2(), face.faceZ() + face.overhang() + 2));
        for (int x = face.x1(); x <= face.x2(); x++) {
            for (int z = face.faceZ() - 4; z <= NaturalPlan.faceZ(face, x, face.y2()); z++) {
                top.put(x, z, true);
            }
        }
        flora(top, 0.35, 3.0, null);
        return changed;
    }

    /**
     * Roughens cave and Nether walls and ceilings in the box: exposed rock bulges a block into the open where a seeded 3D
     * field is high and pits a block back where it is low (only with rock behind, so no hole opens through). Floors (rock
     * open only above) and the keep-out columns stay as they are. {@code amount} 0 to 1 is the share touched. Returns
     * blocks changed.
     */
    public int roughen(DemoSite.Box box, List<DemoSite.Rect> keepOut, double amount) {
        List<int[]> bulges = new ArrayList<>();
        List<int[]> pits = new ArrayList<>();
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                boolean kept = false;
                for (DemoSite.Rect rect : keepOut) {
                    kept |= rect.grow(1).contains(x, z);
                }
                if (kept) {
                    continue;
                }
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Block block = shape.block(x, y, z);
                    if (!rock(block.getType())) {
                        continue;
                    }
                    int[] open = null;
                    for (int[] side : SIDES) {
                        if (shape.block(x + side[0], y + side[1], z + side[2]).getType().isAir()) {
                            open = side;
                            break;
                        }
                    }
                    if (open == null) {
                        continue;
                    }
                    double field = SiteShaping.noise(seed ^ 0x2007L, (x + y * 0.61) / 2.4 + 0.3, (z - y * 0.47) / 2.4 + 0.7) * 0.6
                            + SiteShaping.noise(seed ^ 0x2008L, (x - z * 0.3) / 1.6 + 0.1, y / 1.6 + 0.9) * 0.4;
                    if (field > 1.0 - amount * 0.45) {
                        bulges.add(new int[] {x + open[0], y + open[1], z + open[2], x, y, z});
                    } else if (field < amount * 0.35 && rock(shape.block(x - open[0], y - open[1], z - open[2]).getType())) {
                        pits.add(new int[] {x, y, z});
                    }
                }
            }
        }
        int changed = 0;
        for (int[] bulge : bulges) {
            Block target = shape.block(bulge[0], bulge[1], bulge[2]);
            boolean overFloor = SiteShaping.groundBlock(shape.block(bulge[0], bulge[1] - 1, bulge[2]));
            if (target.getType().isAir() && box.contains(bulge[0], bulge[1], bulge[2]) && !overFloor) {
                target.setBlockData(shape.block(bulge[3], bulge[4], bulge[5]).getBlockData(), false);
                changed++;
            }
        }
        for (int[] pit : pits) {
            shape.set(pit[0], pit[1], pit[2], AIR);
            changed++;
        }
        return changed;
    }

    private static boolean rock(Material type) {
        return type == Material.STONE || type == Material.DEEPSLATE || type == Material.ANDESITE || type == Material.DIORITE
                || type == Material.GRANITE || type == Material.TUFF || type == Material.CALCITE || type == Material.NETHERRACK
                || type == Material.BLACKSTONE || type == Material.BASALT || type == Material.SMOOTH_BASALT || type == Material.SOUL_SOIL
                || type == Material.COBBLED_DEEPSLATE || type == Material.DRIPSTONE_BLOCK;
    }

    // ---- lights ----

    /** A lamp post on the ground: a fence post two or three high with a lantern on top, or an arm with one hanging. */
    public void lampPost(int x, int z, Material fence, boolean arm) {
        int y = shape.ground(x, z) + 1;
        int height = 2 + (int) (NaturalPlan.hash(seed, x, z) * 2);
        for (int dy = 0; dy < height + 2; dy++) {
            clearPlant(x, y + dy, z);
        }
        for (int dy = 0; dy < height; dy++) {
            shape.set(x, y + dy, z, fence.createBlockData());
        }
        if (!arm) {
            shape.set(x, y + height, z, lantern(false));
            return;
        }
        shape.set(x, y + height, z, fence.createBlockData());
        BlockFace side = NaturalPlan.hash(seed ^ 1L, x, z) < 0.5 ? BlockFace.EAST : BlockFace.WEST;
        int armX = x + side.getModX();
        shape.set(armX, y + height, z, fence.createBlockData());
        shape.set(armX, y + height - 1, z, lantern(true));
        connect(x, y + height, z, fence);
        connect(armX, y + height, z, fence);
    }

    /**
     * The lamp a player would put up where they keep coming back to: a lamp post about 3.6 columns from the viewpoint
     * start on the side away from its camera bands ({@link NaturalPlan#lampSpot}), so it lights the start for
     * {@code night-light} and the band cameras see it behind the actor. Returns where it stands.
     */
    public SiteShaping.Point startLamp(DemoSite.Viewpoint viewpoint, Material fence) {
        List<DemoSite.Rect> bands = new ArrayList<>();
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            bands.add(band.rect());
        }
        SiteShaping.Point spot = NaturalPlan.lampSpot(viewpoint.at().x(), viewpoint.at().z(), bands, 3.0, 2.0);
        lampPost(spot.x(), spot.z(), fence, NaturalPlan.hash(seed, spot.x(), spot.z()) < 0.5);
        return spot;
    }

    /** A lit campfire on the ground, with log seats on up to two sides when {@code seats}. */
    public void campfire(int x, int z, boolean seats) {
        int y = shape.ground(x, z) + 1;
        clearPlant(x, y, z);
        Campfire fire = (Campfire) Material.CAMPFIRE.createBlockData();
        fire.setLit(true);
        fire.setSignalFire(false);
        shape.set(x, y, z, fire);
        if (!seats) {
            return;
        }
        int[][] spots = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
        int first = (int) (NaturalPlan.hash(seed, x, z) * 4);
        for (int count = 0; count < 2; count++) {
            int[] spot = spots[(first + count) % 4];
            int sx = x + spot[0];
            int sz = z + spot[1];
            int sy = shape.ground(sx, sz) + 1;
            if (Math.abs(sy - y) > 1 || !shape.block(sx, sy, sz).getType().isAir() && !SiteShaping.vegetation(shape.block(sx, sy, sz).getType())) {
                continue;
            }
            clearPlant(sx, sy, sz);
            Orientable log = (Orientable) Material.SPRUCE_LOG.createBlockData();
            log.setAxis(spot[0] == 0 ? org.bukkit.Axis.X : org.bukkit.Axis.Z);
            shape.set(sx, sy, sz, log);
        }
    }

    /** A wall torch on the face of the block behind it ({@code facing} points away from that block). */
    public void wallTorch(int x, int y, int z, BlockFace facing) {
        Directional torch = (Directional) Material.WALL_TORCH.createBlockData();
        torch.setFacing(facing);
        shape.set(x, y, z, torch);
    }

    /** A lantern hanging from the block above (x, y + 1, z). */
    public void hangingLantern(int x, int y, int z) {
        shape.set(x, y, z, lantern(true));
    }

    /**
     * Lamp posts along a path spine, every {@code spacing} columns of spine, set {@code offset} columns to alternating
     * sides and skipped where a post would stand on the path or inside a keep-out rect. Returns posts placed.
     */
    public int lightPath(List<SiteShaping.Point> spine, int spacing, int offset, Material fence, List<DemoSite.Rect> keepOut) {
        int placed = 0;
        for (int index = spacing / 2; index + 1 < spine.size(); index += spacing) {
            SiteShaping.Point point = spine.get(index);
            SiteShaping.Point next = spine.get(index + 1);
            int dx = next.x() - point.x();
            int dz = next.z() - point.z();
            int side = placed % 2 == 0 ? 1 : -1;
            int x = point.x() - dz * offset * side;
            int z = point.z() + dx * offset * side;
            boolean blocked = shape.block(x, shape.ground(x, z), z).getType() == Material.DIRT_PATH;
            for (DemoSite.Rect rect : keepOut) {
                blocked |= rect.contains(x, z);
            }
            if (blocked) {
                continue;
            }
            lampPost(x, z, fence, placed % 3 == 2);
            placed++;
        }
        return placed;
    }

    private static BlockData lantern(boolean hanging) {
        Lantern lantern = (Lantern) Material.LANTERN.createBlockData();
        lantern.setHanging(hanging);
        return lantern;
    }

    private void connect(int x, int y, int z, Material fence) {
        Block block = shape.block(x, y, z);
        if (!(block.getBlockData() instanceof org.bukkit.block.data.MultipleFacing data)) {
            return;
        }
        for (BlockFace face : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Material next = shape.block(x + face.getModX(), y, z + face.getModZ()).getType();
            data.setFace(face, next == fence || next.isOccluding());
        }
        block.setBlockData(data, false);
    }
}
