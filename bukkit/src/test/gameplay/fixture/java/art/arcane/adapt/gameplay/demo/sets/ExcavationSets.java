package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

public final class ExcavationSets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    /** The shaft column's centre; the actor start (5.5, 0, 6.5) stands on it. */
    private static final int SHAFT_X = 5;
    private static final int SHAFT_Z = 6;
    private static final int SHAFT_DEPTH = 8;
    private static final DemoSet.Pose CAMERA_MOUND = new DemoSet.Pose(6.5, 3.5, 5.5, 143.1f, 13.0f);
    private static final List<int[]> OUTCROP_ORES = List.of(new int[]{-3, 1, -5}, new int[]{2, 0, -6}, new int[]{0, 1, -7},
            new int[]{4, 1, -4}, new int[]{-1, 0, -4});
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("excavation-shaft", new DemoSet.Pose(5.5, 0, 6.5, 180f, 0f), new DemoSet.Pose(10.0, 3.5, 6.5, 90f, 32f), false,
                    List.of(), ExcavationSets::buildShaft),
            new SimpleSet("excavation-bank", ACTOR_NORTH, new DemoSet.Pose(5.5, 3.2, 4.5, 137.7f, 12.9f), false, List.of(),
                    ExcavationSets::buildBank),
            new SimpleSet("excavation-mound", ACTOR_NORTH, CAMERA_MOUND, false, List.of(), ExcavationSets::buildMound),
            new SimpleSet("excavation-seismic", ACTOR_NORTH, CAMERA_MOUND, false, List.of(), ExcavationSets::buildSeismic),
            new SimpleSet("excavation-dig-site", ACTOR_NORTH, new DemoSet.Pose(5.5, 5.0, 4.5, 144.5f, 34.9f), false, List.of(),
                    ExcavationSets::buildDigSite),
            new SimpleSet("excavation-mudflat", new DemoSet.Pose(0.5, -1, 0.5, 180f, 0f), new DemoSet.Pose(5.5, 2.4, 4.5, 140.2f, 13.7f),
                    false, List.of(), ExcavationSets::buildMudflat),
            new SimpleSet("excavation-horde", ACTOR_NORTH, new DemoSet.Pose(9.5, 4.0, 6.5, 138.0f, 13.4f), false,
                    List.of(new DemoSet.Sparring("ZOMBIE", -2.5, 0, -3.5), new DemoSet.Sparring("ZOMBIE", 0.5, 0, -4.5),
                            new DemoSet.Sparring("ZOMBIE", 3.5, 0, -3.5)), SimpleSet.OPEN_PLATE),
            new SimpleSet("excavation-outcrop", ACTOR_NORTH, new DemoSet.Pose(7.5, 3.5, 4.5, 143.6f, 9.6f), false, List.of(),
                    ExcavationSets::buildOutcrop),
            new SimpleSet("excavation-workbench", ACTOR_NORTH, new DemoSet.Pose(4.5, 2.6, 3.5, 135.0f, 17.0f), false, List.of(),
                    ExcavationSets::buildWorkbench)
    );

    @Override
    public String skill() {
        return "excavation";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    /**
     * Ground to dig down through, sunk into the floor beside the origin: a 3 x 3 column with grass on top, six of dirt and
     * a stone layer holding a lava cell, with stone under the lava. Nothing stands above the ground, so it reads as a
     * patch of ordinary turf on a site and on the plate alike.
     */
    private static void buildShaft(World world, int x, int y, int z) {
        int cx = x + SHAFT_X;
        int cz = z + SHAFT_Z;
        int bottom = y - SHAFT_DEPTH;
        DemoGeometry.fill(world, Material.AIR, cx - 1, y, cz - 1, cx + 1, y + 3, cz + 1);
        DemoGeometry.fill(world, Material.STONE, cx - 1, bottom - 1, cz - 1, cx + 1, bottom, cz + 1);
        DemoGeometry.fill(world, Material.DIRT, cx - 1, bottom + 1, cz - 1, cx + 1, y - 2, cz + 1);
        DemoGeometry.fill(world, Material.GRASS_BLOCK, cx - 1, y - 1, cz - 1, cx + 1, y - 1, cz + 1);
        world.getBlockAt(cx, bottom, cz).setType(Material.LAVA, false);
    }

    /** The river cutbank faces the channel. Keep a straight run from the opposite shore to the dig face. */
    private static void riverCrossing(World world, int x, int y, int z) {
        if (!SeaborneSets.onSite(world) || world.getBlockAt(x, y - 3, z + 6).getType() != Material.WATER) {
            return;
        }
        for (int step = 3; step <= 13; step++) {
            boolean pier = (step - 3) % 3 == 0 || step == 13;
            for (int side = -1; side <= 1; side++) {
                int bx = x + side;
                int bz = z + step;
                boolean post = pier && side != 0;
                world.getBlockAt(bx, y - 1, bz).setType(post ? Material.SPRUCE_LOG : Material.SPRUCE_PLANKS, false);
                if (post) {
                    for (int by = y - 2; by >= y - 8; by--) {
                        Block below = world.getBlockAt(bx, by, bz);
                        if (below.getType().isSolid()) {
                            break;
                        }
                        below.setType(Material.SPRUCE_LOG, false);
                    }
                }
            }
        }
    }

    private static void buildBank(World world, int x, int y, int z) {
        riverCrossing(world, x, y, z);
        shoulder(world, x - 2, z - 7, x + 2, z - 1, y, 4, Material.GRASS_BLOCK);
        DemoGeometry.fill(world, Material.CLAY, x - 2, y, z - 7, x + 2, y + 2, z - 1);
        DemoGeometry.fill(world, Material.GRASS_BLOCK, x - 2, y + 3, z - 7, x + 2, y + 3, z - 1);
        exposure(world, x - 2, x + 2, y, y + 2, z - 1, Material.CLAY);
    }

    private static void buildMound(World world, int x, int y, int z) {
        riverCrossing(world, x, y, z);
        shoulder(world, x - 3, z - 7, x + 3, z - 2, y, 3, Material.PODZOL);
        DemoGeometry.fill(world, Material.DIRT, x - 3, y, z - 7, x + 3, y + 1, z - 2);
        DemoGeometry.fill(world, Material.PODZOL, x - 3, y + 2, z - 7, x + 3, y + 2, z - 2);
        mottle(world, x - 3, x + 3, y, y + 1, z - 7, z - 2);
        exposure(world, x - 3, x + 3, y, y + 1, z - 2, null);
    }

    private static void buildSeismic(World world, int x, int y, int z) {
        shoulder(world, x - 2, z - 6, x + 2, z - 2, y, 3, Material.GRASS_BLOCK);
        DemoGeometry.fill(world, Material.DIRT, x - 2, y, z - 6, x + 2, y + 1, z - 2);
        DemoGeometry.fill(world, Material.GRASS_BLOCK, x - 2, y + 2, z - 6, x + 2, y + 2, z - 2);
        mottle(world, x - 2, x + 2, y, y + 1, z - 6, z - 2);
        exposure(world, x - 2, x + 2, y, y + 1, z - 2, null);
        world.getBlockAt(x, y, z - 5).setType(Material.GOLD_ORE, false);
    }

    /**
     * On a site a dug face set into a bank must not read as a laid rectangle: the two top corners of the exposure crumble
     * to bank soil, a bottom corner now and then, and the exposed material ({@code core}, or the face's own soil when
     * null) runs on past the side edges into the shoulder in a ragged lens a row or two high. Tufts grow along the turf
     * lip. The columns in front of the actor keep their material, so every dig lands where it did; the plate is unchanged.
     */
    private static void exposure(World world, int x1, int x2, int y1, int y2, int front, Material core) {
        if (!SeaborneSets.onSite(world)) {
            return;
        }
        for (int cz = front; cz >= front - 1; cz--) {
            for (int cx : new int[] {x1, x2}) {
                world.getBlockAt(cx, y2, cz).setType(bankSoil(cx, y2, cz), false);
                if (roll(cx, y1, cz, 2) == 0) {
                    world.getBlockAt(cx, y1, cz).setType(bankSoil(cx, y1, cz), false);
                }
            }
            for (int cy = y1; cy < y2; cy++) {
                for (int cx : new int[] {x1 - 1, x2 + 1, x1 - 2, x2 + 2}) {
                    boolean near = cx == x1 - 1 || cx == x2 + 1;
                    Block block = world.getBlockAt(cx, cy, cz);
                    if (block.getType().isSolid() && roll(cx, cy, cz, near ? 5 : 4) < (near ? 3 : 1)) {
                        block.setType(core != null ? core : bankSoil(cx, cy, cz), false);
                    }
                }
            }
        }
        for (int cx = x1 - 2; cx <= x2 + 2; cx++) {
            for (int cy = y2 + 1; cy <= y2 + 4; cy++) {
                Block lip = world.getBlockAt(cx, cy, front);
                Block above = lip.getRelative(0, 1, 0);
                if ((lip.getType() == Material.GRASS_BLOCK || lip.getType() == Material.PODZOL) && above.getType().isAir()) {
                    int pick = roll(cx, cy, front, 6);
                    if (pick < 2) {
                        above.setType(pick == 0 ? Material.SHORT_GRASS : Material.FERN, false);
                    }
                    break;
                }
            }
        }
    }

    /** On a site a soil fill takes the bank's mixed soil (dirt, coarse dirt, rooted dirt), not one flat colour. */
    private static void mottle(World world, int x1, int x2, int y1, int y2, int z1, int z2) {
        if (!SeaborneSets.onSite(world)) {
            return;
        }
        for (int cx = x1; cx <= x2; cx++) {
            for (int cy = y1; cy <= y2; cy++) {
                for (int cz = z1; cz <= z2; cz++) {
                    Material soil = bankSoil(cx, cy, cz);
                    world.getBlockAt(cx, cy, cz).setType(soil == Material.GRAVEL ? Material.DIRT : soil, false);
                }
            }
        }
    }

    private static int roll(int x, int y, int z, int sides) {
        long hash = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        return (int) Math.floorMod(hash ^ hash >>> 32, (long) sides);
    }

    /**
     * On a natural site a raised prop would stand as a box on the lawn; this banks soil against its west, north and east
     * sides, a block lower per step out with a jittered edge, so it reads as a knoll the actor digs into from the south.
     * Only air is filled, so the site's own slopes win; the flat plate keeps the bare prop.
     */
    private static void shoulder(World world, int x1, int z1, int x2, int z2, int y, int height, Material top) {
        if (!SeaborneSets.onSite(world)) {
            return;
        }
        int reach = height + 2;
        for (int cx = x1 - reach; cx <= x2 + reach; cx++) {
            for (int cz = z1 - reach; cz <= z2 + 1; cz++) {
                int ox = Math.max(Math.max(x1 - cx, cx - x2), 0);
                int oz = Math.max(Math.max(z1 - cz, cz - z2), 0);
                if (ox == 0 && oz == 0 || cz > z2 && ox == 0 || !world.getBlockAt(cx, y - 1, cz).getType().isSolid()) {
                    continue;
                }
                double distance = Math.sqrt(ox * ox + oz * oz);
                double wobble = 0.5 + 0.5 * Math.sin(cx * 0.71 + cz * 0.43) * Math.cos(cz * 0.62 - cx * 0.29);
                int columnTop = y + height - 1 - (int) Math.floor(distance * 0.85 + wobble * 0.9);
                for (int cy = y; cy <= columnTop; cy++) {
                    Block block = world.getBlockAt(cx, cy, cz);
                    if (block.getType().isAir() || block.getType() == Material.SHORT_GRASS || block.getType() == Material.TALL_GRASS) {
                        block.setType(cy == columnTop ? top : bankSoil(cx, cy, cz), false);
                    }
                }
            }
        }
    }

    /** Banked soil is mostly dirt with flecks of coarse dirt, rooted dirt and gravel, so a cut face is never one flat colour. */
    private static Material bankSoil(int x, int y, int z) {
        long hash = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        hash ^= hash >>> 31;
        int roll = (int) Math.floorMod(hash * 0xBF58476D1CE4E5B9L >>> 40, 100L);
        return roll < 70 ? Material.DIRT : roll < 84 ? Material.COARSE_DIRT : roll < 93 ? Material.ROOTED_DIRT : Material.GRAVEL;
    }

    private static void buildDigSite(World world, int x, int y, int z) {
        Material[] was = new Material[7 * 5];
        for (int cx = x - 3; cx <= x + 3; cx++) {
            for (int cz = z - 5; cz <= z - 1; cz++) {
                was[(cx - x + 3) * 5 + (cz - z + 5)] = world.getBlockAt(cx, y - 1, cz).getType();
            }
        }
        DemoGeometry.fill(world, Material.SANDSTONE, x - 3, y - 4, z - 5, x + 3, y - 4, z - 1);
        DemoGeometry.fill(world, Material.SAND, x - 3, y - 3, z - 5, x + 3, y - 1, z - 1);
        if (!SeaborneSets.onSite(world)) {
            return;
        }
        // on a site the patch's rim frays back into the ground that was there, so the sand reads as part of it
        for (int cx = x - 3; cx <= x + 3; cx++) {
            for (int cz = z - 5; cz <= z - 1; cz++) {
                // the three cells in front of the actor stay sand: the dig starts there
                boolean rim = cx == x - 3 || cx == x + 3 || cz == z - 5 || cz == z - 1 && Math.abs(cx - x) >= 2;
                boolean corner = (cx == x - 3 || cx == x + 3) && (cz == z - 5 || cz == z - 1);
                Material before = was[(cx - x + 3) * 5 + (cz - z + 5)];
                if ((corner || rim && Math.floorMod(cx * 31 + cz * 17, 3) == 0) && before.isSolid()) {
                    world.getBlockAt(cx, y - 1, cz).setType(before, false);
                }
            }
        }
        for (int[] spill : new int[][] {{-4, -3}, {4, -2}, {-1, -6}, {2, 0}}) {
            Block block = world.getBlockAt(x + spill[0], y - 1, z + spill[1]);
            if (block.getType() == Material.GRASS_BLOCK && world.getBlockAt(x + spill[0], y, z + spill[1]).getType().isAir()) {
                block.setType(Material.SAND, false);
            }
        }
    }

    private static void buildMudflat(World world, int x, int y, int z) {
        shoulder(world, x - 2, z - 5, x + 2, z - 2, y, 3, Material.GRASS_BLOCK);
        DemoGeometry.fill(world, Material.DIRT, x - 1, y - 2, z - 1, x + 1, y - 2, z + 1);
        DemoGeometry.fill(world, Material.WATER, x - 1, y - 1, z - 1, x + 1, y - 1, z + 1);
        DemoGeometry.fill(world, Material.MUD, x - 2, y, z - 5, x + 2, y + 2, z - 2);
        exposure(world, x - 2, x + 2, y, y + 2, z - 2, Material.MUD);
        seep(world, x, y, z);
    }

    /**
     * On a site the square of water the actor stands in spreads into a seep: about half the cells around it on the west,
     * east and south go to shallow water over mud, and the turf around the water turns to mud in patches.
     */
    private static void seep(World world, int x, int y, int z) {
        if (!SeaborneSets.onSite(world)) {
            return;
        }
        for (int cx = x - 3; cx <= x + 3; cx++) {
            for (int cz = z - 1; cz <= z + 3; cz++) {
                int ring = Math.max(Math.abs(cx - x), Math.abs(cz - z));
                if (ring < 2) {
                    continue;
                }
                Block ground = world.getBlockAt(cx, y - 1, cz);
                if (!ground.getType().isSolid() || !world.getBlockAt(cx, y, cz).getType().isAir()) {
                    continue;
                }
                int pick = roll(cx, y, cz, 8);
                if (ring == 2 && pick < 4 && world.getBlockAt(cx, y - 2, cz).getType().isSolid()) {
                    ground.setType(Material.WATER, false);
                    world.getBlockAt(cx, y - 2, cz).setType(Material.MUD, false);
                } else if (pick < (ring == 2 ? 6 : 3)) {
                    ground.setType(Material.MUD, false);
                }
            }
        }
    }

    private static void buildOutcrop(World world, int x, int y, int z) {
        shoulder(world, x - 5, z - 8, x + 5, z - 3, y, 4, Material.GRASS_BLOCK);
        DemoGeometry.fill(world, Material.STONE, x - 5, y, z - 8, x + 5, y + 1, z - 3);
        DemoGeometry.fill(world, Material.DIRT, x - 5, y + 2, z - 8, x + 5, y + 2, z - 3);
        DemoGeometry.fill(world, Material.GRASS_BLOCK, x - 5, y + 3, z - 8, x + 5, y + 3, z - 3);
        if (SeaborneSets.onSite(world)) {
            weatherOutcrop(world, x, y, z);
        }
        for (int[] ore : OUTCROP_ORES) {
            world.getBlockAt(x + ore[0], y + ore[1], z + ore[2]).setType(Material.DIAMOND_ORE, false);
        }
    }

    /**
     * On a site the outcrop is rock breaking out of the bank, not a band: the rock's top rises and falls a block along
     * it, so the soil over it is one to three deep; the rock is stone with andesite, tuff and cobble in it and moss on
     * its exposed top; the face steps back a cell in places, and the end columns sink into the soil. The ore cells stay.
     */
    private static void weatherOutcrop(World world, int x, int y, int z) {
        Material[] rock = {Material.STONE, Material.STONE, Material.ANDESITE, Material.TUFF, Material.COBBLESTONE, Material.STONE};
        for (int cx = x - 5; cx <= x + 5; cx++) {
            int end = Math.abs(cx - x) >= 5 ? 1 : 0;
            int rise = roll(cx, y, z, 3) == 0 ? 1 : 0;
            int rockTop = y + 1 + rise - end - (Math.abs(cx - x) == 4 && roll(cx, y + 1, z, 2) == 0 ? 1 : 0);
            for (int cz = z - 8; cz <= z - 3; cz++) {
                boolean front = cz == z - 3;
                boolean stepped = front && roll(cx, y + 2, cz, 3) == 0;
                for (int cy = y; cy <= y + 3; cy++) {
                    Block block = world.getBlockAt(cx, cy, cz);
                    Material type;
                    if (cy <= rockTop) {
                        type = rock[roll(cx, cy, cz, rock.length)];
                        if (cy == rockTop && front && roll(cx, cy, cz + 1, 3) == 0) {
                            type = Material.MOSSY_COBBLESTONE;
                        }
                    } else if (cy == y + 3) {
                        type = Material.GRASS_BLOCK;
                    } else {
                        type = bankSoil(cx, cy, cz) == Material.GRAVEL ? Material.COARSE_DIRT : bankSoil(cx, cy, cz);
                    }
                    if (stepped && cy >= y + 2 && cy <= y + 3) {
                        type = Material.AIR;
                    }
                    block.setType(type, false);
                }
                if (stepped && world.getBlockAt(cx, y + 1, cz).getType().isSolid()) {
                    Block ledge = world.getBlockAt(cx, y + 2, cz);
                    if (ledge.getType().isAir() && roll(cx, y + 2, cz, 2) == 0) {
                        ledge.setType(Material.MOSS_CARPET, false);
                    }
                }
            }
        }
    }

    private static void buildWorkbench(World world, int x, int y, int z) {
        world.getBlockAt(x, y, z - 1).setType(Material.CRAFTING_TABLE, false);
        DemoGeometry.fill(world, Material.STONE, x - 2, y, z - 2, x + 2, y, z - 2);
        DemoGeometry.fill(world, Material.STONE, x - 3, y, z - 3, x, y, z - 3);
        world.getBlockAt(x - 2, y + 1, z - 2).setType(Material.STONE, false);
        world.getBlockAt(x - 1, y + 1, z - 2).setType(Material.OAK_LOG, false);
        world.getBlockAt(x, y + 1, z - 2).setType(Material.DIRT, false);
        world.getBlockAt(x + 1, y + 1, z - 2).setType(Material.COBWEB, false);
        world.getBlockAt(x + 2, y, z - 2).setType(Material.GRASS_BLOCK, false);
        world.getBlockAt(x - 3, y + 1, z - 3).setType(Material.IRON_ORE, false);
        world.getBlockAt(x - 1, y + 1, z - 3).setType(Material.OAK_PLANKS, false);
        world.getBlockAt(x, y + 1, z - 3).setType(Material.SAND, false);
    }
}
