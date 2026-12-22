package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * Terrain work shared by the quarry, cave and cliff dressers: rock palettes, column cuts and fills, and the clean-up a
 * cut leaves behind (leaves with no trunk, gravel over air, fluid opened to air). Coordinates are anchor-relative.
 */
final class RockWork {
    static final Set<Material> ROCK = Set.of(Material.STONE, Material.ANDESITE, Material.DIORITE, Material.GRANITE, Material.TUFF,
            Material.DEEPSLATE, Material.COBBLESTONE, Material.CALCITE);
    private static final Set<Material> LOOSE = Set.of(Material.GRAVEL, Material.SAND, Material.RED_SAND, Material.SUSPICIOUS_GRAVEL,
            Material.SUSPICIOUS_SAND);
    static final Set<Material> SOIL = Set.of(Material.DIRT, Material.COARSE_DIRT, Material.GRASS_BLOCK, Material.ROOTED_DIRT,
            Material.PODZOL, Material.GRAVEL);
    private static final int LEAF_REACH = 5;

    private RockWork() {
    }

    /**
     * Bedded rock: strata of stone, andesite and tuff that dip slightly and wander up and down by a block or two, broken
     * by andesite blobs and tuff flecks. No pale diorite or pink granite: on camera a single such block reads as a
     * placed prop. Only stone-family blocks, so a face test still passes.
     */
    static BlockData rock(long seed, int x, int y, int z) {
        double warp = (SiteShaping.noise(seed ^ 0x7F4A7C15L, x / 9.0 + 0.3, z / 9.0 + 0.7) - 0.5) * 3.2;
        double level = y + warp + x * 0.07 - z * 0.04;
        int bed = (int) Math.floor(level / 1.7);
        double kind = hash(seed ^ 0x5851F42DL, bed, 0, 0);
        double blob = SiteShaping.noise(seed, x / 4.0 + y * 0.31, z / 4.0 - y * 0.27);
        double fleck = SiteShaping.noise(seed ^ 0x2545F4914F6CDD1DL, x / 2.5 - y * 0.19, z / 2.5 + y * 0.23);
        if (fleck > 0.93) {
            return Material.TUFF.createBlockData();
        }
        if (blob > 0.74) {
            return Material.ANDESITE.createBlockData();
        }
        if (kind < 0.2) {
            return Material.TUFF.createBlockData();
        }
        if (kind < 0.42) {
            return (hash(seed, x, y, z) < 0.85 ? Material.ANDESITE : Material.STONE).createBlockData();
        }
        return Material.STONE.createBlockData();
    }

    /** Hash in [0, 1) for one cell, for sparse scatter that should not follow the noise blobs. */
    static double hash(long seed, int x, int y, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xD1B54A32D192ED03L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    static boolean rock(Material type) {
        return ROCK.contains(type) || SiteShaping.ore(type);
    }

    /** Air and everything a cut removes along with the ground: plants, trees, snow. */
    static boolean clearable(Material type) {
        return type.isAir() || SiteShaping.vegetation(type) || Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type)
                || type == Material.SNOW || type == Material.VINE;
    }

    /** Leaves left hanging with no log within reach after a cut: they would decay on the first random tick. */
    static int strayLeaves(SiteShaping shape, DemoSite.Box box) {
        int removed = 0;
        BlockData air = Material.AIR.createBlockData();
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Block block = shape.block(x, y, z);
                    if (!Tag.LEAVES.isTagged(block.getType())) {
                        continue;
                    }
                    if (block.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves && leaves.isPersistent()) {
                        continue;
                    }
                    if (!logNear(shape, x, y, z)) {
                        block.setBlockData(air, false);
                        removed++;
                    }
                }
            }
        }
        return removed;
    }

    private static boolean logNear(SiteShaping shape, int x, int y, int z) {
        for (int dx = -LEAF_REACH; dx <= LEAF_REACH; dx++) {
            int restX = LEAF_REACH - Math.abs(dx);
            for (int dy = -restX; dy <= restX; dy++) {
                int restY = restX - Math.abs(dy);
                for (int dz = -restY; dz <= restY; dz++) {
                    if (Tag.LOGS.isTagged(shape.block(x + dx, y + dy, z + dz).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Gravel and sand resting on air or fluid would fall at the first update; they become rock in place. */
    static int supportLoose(SiteShaping shape, long seed, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Block block = shape.block(x, y, z);
                    if (!LOOSE.contains(block.getType())) {
                        continue;
                    }
                    Material below = shape.block(x, y - 1, z).getType();
                    if (below.isAir() || below == Material.WATER || below == Material.LAVA || SiteShaping.vegetation(below)) {
                        boolean sandy = block.getType() == Material.SAND || block.getType() == Material.RED_SAND;
                        block.setBlockData(sandy ? Material.SANDSTONE.createBlockData() : rock(seed, x, y, z), false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /**
     * Lava with open air beside or below it anywhere in the box becomes rock, so no natural lava fall left exposed by a cut
     * starts flowing when the template's chunks first tick and changes V.
     */
    static int sealLava(SiteShaping shape, long seed, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    if (shape.block(x, y, z).getType() != Material.LAVA) {
                        continue;
                    }
                    boolean open = shape.block(x + 1, y, z).getType().isAir() || shape.block(x - 1, y, z).getType().isAir()
                            || shape.block(x, y, z + 1).getType().isAir() || shape.block(x, y, z - 1).getType().isAir()
                            || shape.block(x, y - 1, z).getType().isAir();
                    if (open) {
                        shape.set(x, y, z, rock(seed, x, y, z));
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** Fluid cells in the box that touch air on a side or from below: a cut opened them, so they become rock. */
    static int sealFluids(SiteShaping shape, long seed, DemoSite.Box box) {
        int changed = 0;
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Block block = shape.block(x, y, z);
                    if (!block.isLiquid()) {
                        continue;
                    }
                    boolean open = shape.block(x + 1, y, z).getType().isAir() || shape.block(x - 1, y, z).getType().isAir()
                            || shape.block(x, y, z + 1).getType().isAir() || shape.block(x, y, z - 1).getType().isAir()
                            || shape.block(x, y - 1, z).getType().isAir();
                    if (open) {
                        block.setBlockData(rock(seed, x, y, z), false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    // ---- faces ----

    /**
     * Bedded rock for a face: layers from {@code layers} about {@code thickness} high that tilt along x and dip a little
     * into the hill ({@link NaturalPlan#stratum}), a cell in twenty taking the next layer so no band is a clean stripe,
     * and {@code ore} (null for none) in streaks along a wavy seam at {@code seamY} ({@link NaturalPlan#seam}).
     */
    record Strata(List<BlockData> layers, double thickness, BlockData ore, double seamY, long seed) {
        BlockData pick(int x, int y, int z) {
            if (ore != null && NaturalPlan.seam(seed, x, y, seamY, 1.4)) {
                return ore;
            }
            int index = NaturalPlan.stratum(seed, x - z / 2, y + Math.floorDiv(z, 5), layers.size(), thickness);
            if (hash(seed ^ 0x51L, x, y, z) < 0.05) {
                index = (index + 1) % layers.size();
            }
            return layers.get(index);
        }

        static Strata of(long seed, double thickness, Material... layers) {
            List<BlockData> data = new ArrayList<>();
            for (Material layer : layers) {
                data.add(layer.createBlockData());
            }
            return new Strata(List.copyOf(data), thickness, null, 0, seed);
        }

        Strata withOre(Material type, double y) {
            return new Strata(layers, thickness, type.createBlockData(), y, seed);
        }
    }

    /** Where the front of a face may stand at (x, y), given the planned front. */
    @FunctionalInterface
    interface FrontLimit {
        int limit(int x, int y, int front);
    }

    /** The front of a carved face at (x, y): {@link NaturalPlan#faceZ} held to the limit. */
    static int front(NaturalPlan.Face face, FrontLimit limit, int x, int y) {
        return limit.limit(x, y, NaturalPlan.faceZ(face, x, y));
    }

    /**
     * Carves a south-facing face: for every column x1..x2 and row y1..top(x), the cells in front of the jittered,
     * ledged and overhanging front ({@link #front}) open to air out to {@code openTo} (or one past the front), and every
     * cell from {@code back} to the front becomes bedded rock, so no slab stands with air behind it. Returns cells changed.
     */
    static int face(SiteShaping shape, NaturalPlan.Face face, IntUnaryOperator top, FrontLimit limit, int openTo, int back, Strata strata) {
        BlockData air = Material.AIR.createBlockData();
        int changed = 0;
        for (int x = face.x1(); x <= face.x2(); x++) {
            int columnTop = Math.min(face.y2(), top.applyAsInt(x));
            for (int y = face.y1(); y <= columnTop; y++) {
                int front = front(face, limit, x, y);
                for (int z = front + 1; z <= Math.max(openTo, front + 1); z++) {
                    if (!shape.block(x, y, z).getType().isAir()) {
                        shape.set(x, y, z, air);
                        changed++;
                    }
                }
                for (int z = Math.min(back, front); z <= front; z++) {
                    shape.set(x, y, z, strata.pick(x, y, z));
                    changed++;
                }
            }
        }
        return changed;
    }

    /**
     * Builds rock up in a column to {@code top}, from the natural ground (soil and plants in the way become rock; a grass
     * top that ends up buried goes with them). Cells above {@code top} up to {@code clearTo} open to air. Returns cells
     * changed.
     */
    static int mass(SiteShaping shape, int x, int z, int top, int clearTo, Strata strata) {
        int changed = 0;
        int natural = shape.ground(x, z);
        for (int y = Math.min(natural, top) - 3; y <= top; y++) {
            Material type = shape.block(x, y, z).getType();
            if (y > natural || SOIL.contains(type) || clearable(type) || type == Material.WATER) {
                shape.set(x, y, z, strata.pick(x, y, z));
                changed++;
            }
        }
        BlockData air = Material.AIR.createBlockData();
        for (int y = top + 1; y <= clearTo; y++) {
            if (!shape.block(x, y, z).getType().isAir()) {
                shape.set(x, y, z, air);
                changed++;
            }
        }
        return changed;
    }

    /** A rubble column on the ground, up to {@code height} high, each piece picked from {@code pieces} by the cell hash. */
    static int rubble(SiteShaping shape, long seed, int x, int z, int height, List<Material> pieces) {
        int ground = shape.ground(x, z);
        int placed = 0;
        for (int y = ground + 1; y <= ground + height; y++) {
            if (!clearable(shape.block(x, y, z).getType())) {
                break;
            }
            Material piece = pieces.get((int) (hash(seed, x, y, z) * pieces.size()));
            shape.set(x, y, z, piece);
            placed++;
        }
        return placed;
    }
}
