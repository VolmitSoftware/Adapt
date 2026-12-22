package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;

public final class RangedSets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_LANE = new DemoSet.Pose(13.5, 3.2, -6.0, 90f, 6f);
    private static final int RANGE_TARGET_Z = -40;
    private static final int FETCH_WALL_Z = -10;
    private static final int CORRIDOR_WEST_X = -3;
    private static final int CORRIDOR_EAST_X = 4;
    private static final int CORRIDOR_NORTH_Z = -30;
    private static final int CORRIDOR_SOUTH_Z = -1;
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("ranged-range", ACTOR_NORTH, new DemoSet.Pose(2.5, 2.8, 4.5, 177.4f, 4f), false, List.of(),
                    RangedSets::buildRange),
            new SimpleSet("ranged-lane", ACTOR_NORTH, CAMERA_LANE, false,
                    List.of(new DemoSet.Sparring("ZOMBIE", 0.5, 0, -12.5)), SimpleSet.OPEN_PLATE),
            new SimpleSet("ranged-column", ACTOR_NORTH, CAMERA_LANE, false,
                    List.of(new DemoSet.Sparring("ZOMBIE", 0.5, 0, -6.5), new DemoSet.Sparring("ZOMBIE", 0.5, 0, -9.5),
                            new DemoSet.Sparring("ZOMBIE", 0.5, 0, -12.5)),
                    SimpleSet.OPEN_PLATE),
            new SimpleSet("ranged-charge", ACTOR_NORTH, new DemoSet.Pose(15.5, 3.6, -7.5, 90f, 7f), false,
                    List.of(new DemoSet.Sparring("ZOMBIE", 0.5, 0, -16.5)), SimpleSet.OPEN_PLATE),
            new SimpleSet("ranged-fetch", ACTOR_NORTH, new DemoSet.Pose(8.5, 2.8, -4.5, 90f, 10f), false, List.of(),
                    RangedSets::buildFetch),
            new SimpleSet("ranged-corridor", ACTOR_NORTH, new DemoSet.Pose(0.5, 8.0, 8.5, 180f, 25f), false, List.of(),
                    RangedSets::buildCorridor)
    );

    @Override
    public String skill() {
        return "ranged";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    /**
     * A target stand: the target face with hay bales stacked behind it, as a butt on the range. On a site the butt stands
     * on hay bales down to the ground, so it never floats where the lane dips.
     */
    private static void buildRange(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.TARGET, x - 1, y, z + RANGE_TARGET_Z, x + 1, y + 2, z + RANGE_TARGET_Z);
        DemoGeometry.fill(world, Material.HAY_BLOCK, x - 1, y, z + RANGE_TARGET_Z - 1, x + 1, y + 1, z + RANGE_TARGET_Z - 1);
        if (AgilitySets.natural(world)) {
            bed(world, Material.HAY_BLOCK, x - 1, x + 1, y, z + RANGE_TARGET_Z - 1, z + RANGE_TARGET_Z);
            backstop(world, x, y, z + RANGE_TARGET_Z, 2);
        }
    }

    private static void buildFetch(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.TARGET, x - 1, y, z + FETCH_WALL_Z, x + 1, y + 3, z + FETCH_WALL_Z);
        DemoGeometry.fill(world, Material.HAY_BLOCK, x - 1, y, z + FETCH_WALL_Z - 1, x + 1, y + 2, z + FETCH_WALL_Z - 1);
        if (AgilitySets.natural(world)) {
            bed(world, Material.HAY_BLOCK, x - 1, x + 1, y, z + FETCH_WALL_Z - 1, z + FETCH_WALL_Z);
            backstop(world, x, y, z + FETCH_WALL_Z, 3);
        }
    }

    /**
     * On a site the target face sits in a butt of hay bales: a column of bales either side of the face, one lower than
     * the other, bales lying across the top of the back row, and a spruce post at one end, so the targets read as part
     * of a butt and not as a panel standing on the grass.
     */
    private static void backstop(World world, int x, int y, int faceZ, int top) {
        for (int side : new int[] {-2, 2}) {
            int height = side < 0 ? top : top - 1;
            for (int bz = faceZ - 1; bz <= faceZ; bz++) {
                int ground = groundBelow(world, x + side, y, bz);
                int columnTop = bz == faceZ ? y + height - 1 : y + height;
                for (int cy = ground + 1; cy <= columnTop; cy++) {
                    world.getBlockAt(x + side, cy, bz).setType(Material.HAY_BLOCK, false);
                }
            }
        }
        for (int bx = x - 1; bx <= x; bx++) {
            org.bukkit.block.Block above = world.getBlockAt(bx, y + top, faceZ - 1);
            if (above.getType().isAir()) {
                org.bukkit.block.data.Orientable bale = (org.bukkit.block.data.Orientable) Material.HAY_BLOCK.createBlockData();
                bale.setAxis(org.bukkit.Axis.X);
                above.setBlockData(bale, false);
            }
        }
        int ground = groundBelow(world, x + 3, y, faceZ - 1);
        for (int cy = ground + 1; cy <= y + top; cy++) {
            world.getBlockAt(x + 3, cy, faceZ - 1).setType(Material.SPRUCE_LOG, false);
        }
    }

    /**
     * Two walls along the lane. The plate gets two straight walls of weathered stone brick, four high. A site gets two
     * old hedgerows along a field lane instead: oak and azalea leaves grown from a footing of field stones down to the
     * ground wherever the lane dips, three high near the shooting line and thinning lower towards the far end.
     */
    private static void buildCorridor(World world, int x, int y, int z) {
        boolean natural = AgilitySets.natural(world);
        for (int wall : new int[] {CORRIDOR_WEST_X, CORRIDOR_EAST_X}) {
            for (int dz = CORRIDOR_NORTH_Z; dz <= CORRIDOR_SOUTH_Z; dz++) {
                if (!natural) {
                    for (int dy = 0; dy <= 3; dy++) {
                        world.getBlockAt(x + wall, y + dy, z + dz).setType(weathered(wall, dy, dz), false);
                    }
                    continue;
                }
                int top = y + ruinHeight(wall, dz);
                int ground = groundBelow(world, x + wall, y, z + dz);
                for (int cy = ground + 1; cy <= top; cy++) {
                    if (cy < y || cy == y && hash(wall, cy, dz) % 4 == 0) {
                        world.getBlockAt(x + wall, cy, z + dz).setType(fieldStone(wall, cy - y, dz), false);
                        continue;
                    }
                    org.bukkit.block.data.type.Leaves leaves = (org.bukkit.block.data.type.Leaves)
                            (hash(wall, cy, dz) % 5 == 0 ? Material.AZALEA_LEAVES : Material.OAK_LEAVES).createBlockData();
                    leaves.setPersistent(true);
                    world.getBlockAt(x + wall, cy, z + dz).setBlockData(leaves, false);
                }
            }
        }
    }

    /**
     * Height of the old wall above the lane at a cell: broken down at the shooter's end, 2 along the shooting stretch,
     * falling to rubble at the far end.
     */
    private static int ruinHeight(int wall, int dz) {
        int pick = hash(wall, 7, dz) % 10;
        int base = dz == -1 ? -1 : dz > -4 ? 0 : dz > -18 ? 2 : dz > -24 ? 1 : 0;
        return base + (pick < 2 ? -1 : pick > 7 ? 1 : 0) + (dz > -18 && pick < 2 ? 1 : 0);
    }

    private static Material fieldStone(int dx, int dy, int dz) {
        int pick = hash(dx, dy, dz) % 10;
        if (dy <= 0) {
            return pick < 5 ? Material.MOSSY_COBBLESTONE : pick < 8 ? Material.COBBLESTONE : Material.MOSSY_STONE_BRICKS;
        }
        return pick < 3 ? Material.MOSSY_COBBLESTONE : pick < 6 ? Material.COBBLESTONE : pick < 8 ? Material.STONE_BRICKS : Material.CRACKED_STONE_BRICKS;
    }

    /** Fills each column of the rect from the ground up to {@code y - 1} with the block, so a prop at y stands on it. */
    private static void bed(World world, Material material, int x1, int x2, int y, int z1, int z2) {
        for (int bx = x1; bx <= x2; bx++) {
            for (int bz = z1; bz <= z2; bz++) {
                for (int cy = groundBelow(world, bx, y, bz) + 1; cy < y; cy++) {
                    world.getBlockAt(bx, cy, bz).setType(material, false);
                }
            }
        }
    }

    /** The highest solid block below y in a column, at most eight down. */
    private static int groundBelow(World world, int x, int y, int z) {
        for (int cy = y - 1; cy >= y - 8; cy--) {
            Material type = world.getBlockAt(x, cy, z).getType();
            if (type.isSolid() && !org.bukkit.Tag.LEAVES.isTagged(type)) {
                return cy;
            }
        }
        return y - 1;
    }

    private static int hash(int dx, int dy, int dz) {
        int hash = (dx * 73856093) ^ (dy * 19349663) ^ (dz * 83492791);
        return Math.floorMod(hash ^ (hash >>> 13), 1000);
    }

    private static Material weathered(int dx, int dy, int dz) {
        int hash = (dx * 73856093) ^ (dy * 19349663) ^ (dz * 83492791);
        int pick = Math.floorMod(hash ^ (hash >>> 13), 10);
        if (dy == 0 && pick < 6) {
            return Material.MOSSY_STONE_BRICKS;
        }
        return pick < 2 ? Material.MOSSY_STONE_BRICKS : pick < 4 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS;
    }
}
