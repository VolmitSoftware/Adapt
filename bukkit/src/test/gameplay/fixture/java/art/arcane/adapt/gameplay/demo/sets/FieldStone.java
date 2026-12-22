package art.arcane.adapt.gameplay.demo.sets;

import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * Weathered stone for props on the natural meadow sites, so a jump pillar reads as a player's cobblestone tower with
 * log corners and a test wall as an old dry-stone wall, not a block of stone bricks. Each cell's stone is picked from a
 * hash of its position, so a rebuild is identical and needs no random state. Walls keep exactly their box, with plants
 * in the free cells round the foot; a tower also gets a skirt of fallen stones and moss one block out.
 */
final class FieldStone {
    private static final Material[] WALL = {Material.COBBLESTONE, Material.COBBLESTONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE,
            Material.MOSSY_COBBLESTONE, Material.STONE, Material.ANDESITE, Material.COBBLESTONE};
    private static final Material[] TOWER = {Material.COBBLESTONE, Material.COBBLESTONE, Material.COBBLESTONE, Material.COBBLESTONE,
            Material.MOSSY_COBBLESTONE, Material.STONE, Material.COBBLESTONE, Material.ANDESITE};

    private static final Material[] FOOT = {Material.SHORT_GRASS, Material.AIR, Material.FERN, Material.SHORT_GRASS, Material.AIR,
            Material.SHORT_GRASS, Material.AIR, Material.TALL_GRASS};
    private static final Material[] TRODDEN = {Material.COARSE_DIRT, Material.COARSE_DIRT, Material.DIRT, Material.COARSE_DIRT,
            Material.ROOTED_DIRT, Material.DIRT};

    private static final Material[] RUBBLE = {Material.MOSSY_COBBLESTONE, Material.COBBLESTONE_SLAB, Material.MOSSY_COBBLESTONE_SLAB,
            Material.COBBLESTONE, Material.MOSSY_COBBLESTONE_SLAB};
    private static final Set<Material> SOIL = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT,
            Material.PODZOL);

    private static final int RIM_WEAR = 22;
    private static final int WEAR_STEP = 26;
    private static final int CORE_WEAR = 78;

    private FieldStone() {
    }

    private static Material pick(Material[] palette, int x, int y, int z) {
        long hash = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 32;
        return palette[(int) Math.floorMod(hash, (long) palette.length)];
    }

    /**
     * A solid dry-stone wall over the box (corners inclusive, any order). On a natural site grass, ferns and moss grow
     * in the free cells along its foot, outside the box.
     */
    static void wall(World world, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    world.getBlockAt(x, y, z).setType(pick(WALL, x, y, z), false);
                }
            }
        }
        if (AgilitySets.natural(world)) {
            foot(world, Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
        }
    }

    private static void foot(World world, int minX, int y, int minZ, int maxX, int maxZ) {
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int z = minZ - 1; z <= maxZ + 1; z++) {
                boolean ring = x < minX || x > maxX || z < minZ || z > maxZ;
                Block cell = world.getBlockAt(x, y, z);
                Material below = world.getBlockAt(x, y - 1, z).getType();
                if (!ring || !cell.getType().isAir() || below != Material.GRASS_BLOCK && below != Material.DIRT && below != Material.COARSE_DIRT) {
                    continue;
                }
                Material plant = FOOT[(int) Math.floorMod(x * 0x2545F491L ^ z * 0x9E3779B9L, (long) FOOT.length)];
                if (plant != Material.AIR) {
                    cell.setType(plant, false);
                }
            }
        }
    }

    /**
     * Worn ground over a flat box at height {@code y} (corners inclusive), the way a lane players keep using wears: the
     * middle of the narrow side is mostly bare coarse dirt, dirt and rooted dirt, and the wear thins toward the long
     * edges so grass runs into it, not a paved strip.
     */
    static void trodden(World world, int x1, int y, int z1, int x2, int z2) {
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);
        boolean alongZ = maxZ - minZ >= maxX - minX;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int inset = alongZ ? Math.min(x - minX, maxX - x) : Math.min(z - minZ, maxZ - z);
                int wear = Math.min(CORE_WEAR, RIM_WEAR + inset * WEAR_STEP);
                if (worn(x, z, wear)) {
                    world.getBlockAt(x, y, z).setType(pick(TRODDEN, x, y, z), false);
                }
            }
        }
    }

    /** A share in [0, 1) from a hash of a column, for the ragged edge of a patch. */
    static double hashShare(int x, int z) {
        long hash = x * 0x2545F4914F6CDD1DL ^ z * 0x9E3779B97F4A7C15L;
        hash ^= hash >>> 33;
        hash *= 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 29;
        return Math.floorMod(hash, 1000L) / 1000.0;
    }

    /** Whether a cell is worn at the given share, from a hash of its column, so a rebuild is identical. */
    static boolean worn(int x, int z, int percent) {
        long hash = x * 0x632BE59BD9B4E019L ^ z * 0x85157AF5L;
        hash ^= hash >>> 31;
        hash *= 0x9E3779B97F4A7C15L;
        hash ^= hash >>> 29;
        return Math.floorMod(hash, 100L) < percent;
    }

    /**
     * A solid tower over the box: log columns on the four vertical corner edges, a stone face and core, and a plank or
     * stone top course a player would stand on. Which wood and stone a tower gets comes from a hash of its footprint, so
     * towers on the same meadow are not copies of each other while a rebuild stays identical.
     */
    static void tower(World world, int x1, int y1, int z1, int x2, int y2, int z2) {
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);
        int bottom = Math.min(y1, y2);
        int top = Math.max(y1, y2);
        Style style = STYLES[(int) Math.floorMod(minX * 31L + minZ * 17L + top * 7L + maxX * 3L, (long) STYLES.length)];
        for (int x = minX; x <= maxX; x++) {
            for (int y = bottom; y <= top; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    boolean corner = (x == minX || x == maxX) && (z == minZ || z == maxZ) && maxX > minX && maxZ > minZ;
                    Material type;
                    if (y == top && top > bottom) {
                        type = style.top();
                    } else if (corner && style.corner() != null) {
                        type = style.corner();
                    } else {
                        type = pick(style.stone(), x, y, z);
                    }
                    world.getBlockAt(x, y, z).setType(type, false);
                }
            }
        }
        if (AgilitySets.natural(world)) {
            skirt(world, minX, bottom, minZ, maxX, maxZ);
        }
    }

    /**
     * Fallen stones, moss and worn earth round a tower's foot on a natural site, so it stands in the meadow as something
     * built there and climbed, not a column dropped onto the grass.
     */
    private static void skirt(World world, int minX, int y, int minZ, int maxX, int maxZ) {
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int z = minZ - 1; z <= maxZ + 1; z++) {
                boolean ring = x < minX || x > maxX || z < minZ || z > maxZ;
                Block cell = world.getBlockAt(x, y, z);
                Block ground = world.getBlockAt(x, y - 1, z);
                if (!ring || !cell.getType().isAir() || !SOIL.contains(ground.getType())) {
                    continue;
                }
                double share = hashShare(x * 3 + 1, z * 5 - 2);
                if (share < 0.45) {
                    ground.setType(pick(TRODDEN, x, y - 1, z), false);
                }
                if (share < 0.22) {
                    cell.setType(pick(RUBBLE, x, y, z), false);
                } else if (share < 0.42) {
                    cell.setType(Material.MOSS_CARPET, false);
                } else {
                    Material plant = FOOT[(int) Math.floorMod(x * 0x2545F491L ^ z * 0x9E3779B9L, (long) FOOT.length)];
                    if (plant != Material.AIR) {
                        cell.setType(plant, false);
                    }
                }
            }
        }
    }

    private record Style(Material corner, Material[] stone, Material top) {
    }

    private static final Style[] STYLES = {
            new Style(Material.OAK_LOG, TOWER, Material.OAK_PLANKS),
            new Style(Material.SPRUCE_LOG, new Material[] {Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.MOSSY_COBBLESTONE,
                    Material.COBBLESTONE, Material.STONE}, Material.SPRUCE_PLANKS),
            new Style(null, new Material[] {Material.STONE, Material.ANDESITE, Material.COBBLESTONE, Material.STONE, Material.TUFF},
                    Material.COBBLESTONE),
            new Style(Material.BIRCH_LOG, new Material[] {Material.ANDESITE, Material.COBBLESTONE, Material.ANDESITE, Material.STONE},
                    Material.BIRCH_PLANKS)
    };
}
