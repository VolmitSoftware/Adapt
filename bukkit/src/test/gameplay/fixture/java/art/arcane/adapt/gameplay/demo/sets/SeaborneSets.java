package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.Axis;

public final class SeaborneSets implements DemoSetProvider {
    private static final int POOL_HALF_WIDTH = 3;
    private static final int POOL_LENGTH = 30;
    private static final int POOL_DEPTH = 3;
    private static final int SHAFT_HALF_WIDTH = 2;
    private static final int SHAFT_NORTH = -7;
    private static final int SHAFT_SOUTH = -2;
    private static final int SHAFT_FLOOR_BELOW_SEA = 8;
    private static final int SHAFT_MIN_DEPTH = 8;
    private static final int SHAFT_MAX_DEPTH = 24;
    private static final int SHAFT_LANTERN_SPACING = 4;
    private static final int WRECK_STERN = -5;
    private static final int WRECK_BOW = -17;
    private static final int WRECK_MAST = -11;
    private static final Material[] SHAFT_STONE = {Material.COBBLESTONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE,
            Material.MOSSY_STONE_BRICKS, Material.STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.COBBLESTONE, Material.ANDESITE};
    private static final DemoSet.Pose ACTOR_DECK = new DemoSet.Pose(0.5, POOL_DEPTH, 0.5, 180f, 0f);
    private static final DemoSet.Pose ACTOR_SUBMERGED = new DemoSet.Pose(0.5, 0, -1.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_DECK = new DemoSet.Pose(10.5, 4.2, -5.0, 90f, 14f);
    private static final DemoSet.Pose CAMERA_LAPS = new DemoSet.Pose(15.5, 4.5, -13.0, 90f, 12f);
    private static final DemoSet.Pose CAMERA_DUEL = new DemoSet.Pose(8.5, 3.2, -2.5, 90f, 12f);
    private static final DemoSet.Pose CAMERA_SHOAL = new DemoSet.Pose(10.5, 3.6, -5.0, 90f, 12f);
    private static final DemoSet.Pose CAMERA_WRECK = new DemoSet.Pose(8.5, 3.2, -3.0, 90f, 12f);
    private static final DemoSet.Pose CAMERA_DIG = new DemoSet.Pose(9.5, 3.8, -2.0, 90f, 12f);
    private static final DemoSet.Pose ACTOR_RIM = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_SHAFT = new DemoSet.Pose(1.6, 2.8, -1.0, -122f, 56f);
    private static final List<DemoSet.Sparring> SHOAL = List.of(
            new DemoSet.Sparring("COD", -1.5, 1, -6.5),
            new DemoSet.Sparring("TROPICAL_FISH", 1.5, 1, -7.5),
            new DemoSet.Sparring("TROPICAL_FISH", -2.0, 1.2, -8.5),
            new DemoSet.Sparring("SALMON", -0.5, 1.5, -9.5),
            new DemoSet.Sparring("COD", 2.0, 0.5, -10.5)
    );
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("seaborne-pool", ACTOR_DECK, CAMERA_DECK, false, List.of(), SeaborneSets::buildPool),
            new SimpleSet("seaborne-swim", ACTOR_SUBMERGED, CAMERA_LAPS, false, List.of(), SeaborneSets::buildPool),
            new SimpleSet("seaborne-duel", ACTOR_SUBMERGED, CAMERA_DUEL, false,
                    List.of(new DemoSet.Sparring("DROWNED", 0.5, 0, -3.5)), SeaborneSets::buildPool),
            new SimpleSet("seaborne-shoal", ACTOR_SUBMERGED, CAMERA_SHOAL, false, SHOAL, SeaborneSets::buildPool),
            new SimpleSet("seaborne-wreck", ACTOR_SUBMERGED, CAMERA_WRECK, false, List.of(), SeaborneSets::buildWreck),
            new SimpleSet("seaborne-dig", ACTOR_DECK, CAMERA_DIG, false, List.of(), SeaborneSets::buildDig),
            new FloodedShaft()
    );

    @Override
    public String skill() {
        return "seaborne";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    /** The natural sites have no flat plate; there the set dresses the cove, well or bank the site already shaped. */
    static boolean onSite(World world) {
        return world.getWorldType() != WorldType.FLAT;
    }

    private static long hash(int x, int y, int z) {
        long hash = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        return hash ^ hash >>> 32;
    }

    private static void buildPool(World world, int x, int y, int z) {
        if (onSite(world)) {
            fillCove(world, x, y, z);
            return;
        }
        int north = z - POOL_LENGTH;
        int top = y + POOL_DEPTH - 1;
        DemoGeometry.fill(world, Material.GLASS, x - POOL_HALF_WIDTH - 1, y, north - 1, x + POOL_HALF_WIDTH + 1, top, north - 1);
        DemoGeometry.fill(world, Material.GLASS, x - POOL_HALF_WIDTH - 1, y, north, x - POOL_HALF_WIDTH - 1, top, z - 1);
        DemoGeometry.fill(world, Material.GLASS, x + POOL_HALF_WIDTH + 1, y, north, x + POOL_HALF_WIDTH + 1, top, z - 1);
        DemoGeometry.fill(world, Material.PRISMARINE_BRICKS, x - POOL_HALF_WIDTH - 1, y, z, x + POOL_HALF_WIDTH + 1, top, z + 2);
        DemoGeometry.fill(world, Material.SAND, x - POOL_HALF_WIDTH, y - 1, north, x + POOL_HALF_WIDTH, y - 1, z - 1);
        DemoGeometry.fill(world, Material.WATER, x - POOL_HALF_WIDTH, y, north, x + POOL_HALF_WIDTH, top, z - 1);
    }

    /** Tops up the channel the shore dresser dug: water into any air under the surface, nothing built. */
    private static void fillCove(World world, int x, int y, int z) {
        for (int cx = x - POOL_HALF_WIDTH; cx <= x + POOL_HALF_WIDTH; cx++) {
            for (int cz = z - POOL_LENGTH; cz <= z - 1; cz++) {
                for (int cy = y; cy < y + POOL_DEPTH; cy++) {
                    Block block = world.getBlockAt(cx, cy, cz);
                    if (block.getType().isAir()) {
                        block.setType(Material.WATER, false);
                    }
                }
            }
        }
    }

    private static void buildDig(World world, int x, int y, int z) {
        buildPool(world, x, y, z);
        DemoGeometry.fill(world, Material.CLAY, x - 1, y, z - 5, x + 1, y + 1, z - 4);
        if (onSite(world)) {
            for (int cx = x - 2; cx <= x + 2; cx++) {
                for (int cz = z - 7; cz <= z - 3; cz++) {
                    if (Math.floorMod(hash(cx, y - 1, cz), 3L) != 0) {
                        world.getBlockAt(cx, y - 1, cz).setType(Material.CLAY, false);
                    }
                }
            }
        }
    }

    private static void buildWreck(World world, int x, int y, int z) {
        buildPool(world, x, y, z);
        BlockData chest = Material.CHEST.createBlockData();
        ((Directional) chest).setFacing(BlockFace.SOUTH);
        ((Waterlogged) chest).setWaterlogged(true);
        if (onSite(world)) {
            hull(world, x, y, z);
        }
        world.getBlockAt(x, y, z + WRECK_STERN).setBlockData(chest, false);
    }

    /**
     * The aft half of a dark oak ship sunk on the channel bed and broken off at the stern, so the actor swims straight in
     * to the chest: a keel and floor bedded in the sand, a rounded bilge, the port side standing in ribs with planks gone,
     * the starboard side heeled over and drifted with sand, a stretch of deck with an open hatch, a pointed bow, the mast
     * snapped at its step and fallen over the port rail, and cargo spilled at the break.
     */
    private static void hull(World world, int x, int y, int z) {
        for (int cz = z + WRECK_BOW; cz <= z + WRECK_STERN; cz++) {
            boolean stern = cz >= z + WRECK_STERN - 1;
            for (int cx = x - 1; cx <= x + 1; cx++) {
                world.getBlockAt(cx, y - 1, cz).setType(Material.DARK_OAK_PLANKS, false);
                world.getBlockAt(cx, y - 2, cz).setType(cx == x ? Material.STRIPPED_DARK_OAK_LOG : Material.SAND, false);
            }
            // port side: bilge plank, then a rib wall two high with planks missing
            world.getBlockAt(x - 2, y - 1, cz).setType(Material.DARK_OAK_PLANKS, false);
            int height = stern ? 0 : Math.floorMod(hash(x - 2, y, cz), 5L) == 0 ? 0 : 1;
            for (int cy = y; cy <= y + height; cy++) {
                boolean gap = !stern && cy == y + 1 && Math.floorMod(hash(x - 2, cy, cz), 4L) == 0;
                if (gap) {
                    continue;
                }
                if (cy == y + height && Math.floorMod(hash(x - 2, cy, cz), 3L) == 0) {
                    wet(world, x - 2, cy, cz, Material.DARK_OAK_SLAB.createBlockData());
                } else {
                    world.getBlockAt(x - 2, cy, cz).setType(Material.DARK_OAK_PLANKS, false);
                }
            }
            if (!stern && Math.floorMod(hash(x - 3, y - 1, cz), 3L) != 0) {
                Stairs bilge = (Stairs) Material.DARK_OAK_STAIRS.createBlockData();
                bilge.setFacing(BlockFace.EAST);
                bilge.setHalf(org.bukkit.block.data.Bisected.Half.TOP);
                wet(world, x - 3, y - 1, cz, bilge);
            }
            // starboard side: heeled to the bed and half drifted over with sand
            world.getBlockAt(x + 2, y - 1, cz).setType(Material.DARK_OAK_PLANKS, false);
            world.getBlockAt(x + 2, y, cz).setType(Math.floorMod(hash(x + 2, y, cz), 5L) < 3 ? Material.SAND : Material.DARK_OAK_PLANKS, false);
            if (Math.floorMod(hash(x + 3, y, cz), 3L) != 0) {
                world.getBlockAt(x + 3, y - 1, cz).setType(Material.SAND, false);
                if (Math.floorMod(hash(x + 3, y + 1, cz), 2L) == 0) {
                    world.getBlockAt(x + 3, y, cz).setType(Material.SAND, false);
                }
            }
        }
        // a stretch of the main deck still spans the port half forward, with a hatch left open
        for (int cz = z + WRECK_BOW + 1; cz <= z + WRECK_MAST - 1; cz++) {
            for (int cx = x - 1; cx <= x; cx++) {
                if (Math.floorMod(hash(cx, y + 1, cz), 5L) == 0) {
                    continue;
                }
                boolean hatch = cx == x && cz == z + WRECK_BOW + 3;
                if (hatch) {
                    org.bukkit.block.data.type.TrapDoor door = (org.bukkit.block.data.type.TrapDoor) Material.DARK_OAK_TRAPDOOR.createBlockData();
                    door.setOpen(true);
                    door.setFacing(BlockFace.SOUTH);
                    door.setHalf(org.bukkit.block.data.Bisected.Half.TOP);
                    wet(world, cx, y + 1, cz, door);
                } else {
                    wet(world, cx, y + 1, cz, Material.DARK_OAK_SLAB.createBlockData("[type=top]"));
                }
            }
        }
        for (int cx = x - 1; cx <= x + 1; cx++) {
            world.getBlockAt(cx, y, z + WRECK_BOW - 1).setType(Material.DARK_OAK_PLANKS, false);
            Stairs stair = (Stairs) Material.DARK_OAK_STAIRS.createBlockData();
            stair.setFacing(BlockFace.SOUTH);
            wet(world, cx, y + 1, z + WRECK_BOW - 1, stair);
        }
        world.getBlockAt(x, y, z + WRECK_BOW - 2).setType(Material.DARK_OAK_PLANKS, false);
        wet(world, x, y + 1, z + WRECK_BOW - 2, Material.DARK_OAK_FENCE.createBlockData());
        world.getBlockAt(x, y - 1, z + WRECK_BOW - 2).setType(Material.SAND, false);
        // the mast stands as a stump at its step and lies fallen across the port rail
        Orientable step = (Orientable) Material.STRIPPED_DARK_OAK_LOG.createBlockData();
        step.setAxis(Axis.Y);
        world.getBlockAt(x, y, z + WRECK_MAST).setBlockData(step, false);
        for (int cx = x - 1; cx >= x - POOL_HALF_WIDTH - 3; cx--) {
            Block block = world.getBlockAt(cx, y + 1, z + WRECK_MAST);
            if (!block.isLiquid() && !block.getType().isAir()) {
                if (cx == x - 2) {
                    continue;
                }
                break;
            }
            Orientable mast = (Orientable) Material.STRIPPED_DARK_OAK_LOG.createBlockData();
            mast.setAxis(Axis.X);
            block.setBlockData(mast, false);
        }
        wet(world, x - 1, y, z + WRECK_STERN - 2, Material.BARREL.createBlockData());
        wet(world, x + 1, y, z + WRECK_STERN - 4, Material.BARREL.createBlockData("[facing=up]"));
        world.getBlockAt(x + 1, y - 1, z + WRECK_STERN + 1).setType(Material.DARK_OAK_PLANKS, false);
        wet(world, x - 1, y - 1, z + WRECK_STERN + 2, Material.DARK_OAK_SLAB.createBlockData());
    }

    private static void wet(World world, int x, int y, int z, BlockData data) {
        if (data instanceof Waterlogged waterlogged) {
            waterlogged.setWaterlogged(true);
        }
        world.getBlockAt(x, y, z).setBlockData(data, false);
    }

    private static final class FloodedShaft implements DemoSet {
        @Override
        public String name() {
            return "seaborne-shaft";
        }

        @Override
        public void build(World world, int x, int y, int z) {
            int floor = floorY(world, y);
            int west = x - SHAFT_HALF_WIDTH;
            int east = x + SHAFT_HALF_WIDTH;
            int north = z + SHAFT_NORTH;
            int south = z + SHAFT_SOUTH;
            List<Material> rim = new ArrayList<>();
            for (int cx = west - 1; cx <= east + 1; cx++) {
                for (int cz = north - 1; cz <= south + 1; cz++) {
                    rim.add(world.getBlockAt(cx, y - 1, cz).getType());
                }
            }
            DemoGeometry.fill(world, Material.PRISMARINE_BRICKS, west - 1, floor - 1, north - 1, east + 1, y - 1, south + 1);
            if (onSite(world)) {
                weather(world, west - 1, floor - 1, north - 1, east + 1, y - 1, south + 1);
                overgrow(world, west - 1, east + 1, north - 1, south + 1, y - 1, rim);
            }
            DemoGeometry.fill(world, Material.WATER, west, floor, north, east, y - 1, south);
            world.getBlockAt(x, floor - 1, (north + south) / 2).setType(Material.SEA_LANTERN, false);
            for (int lanternY = floor + 1; lanternY < y - 1; lanternY += SHAFT_LANTERN_SPACING) {
                world.getBlockAt(x, lanternY, north - 1).setType(Material.SEA_LANTERN, false);
                world.getBlockAt(x, lanternY, south + 1).setType(Material.SEA_LANTERN, false);
                world.getBlockAt(west - 1, lanternY, (north + south) / 2).setType(Material.SEA_LANTERN, false);
                world.getBlockAt(east + 1, lanternY, (north + south) / 2).setType(Material.SEA_LANTERN, false);
            }
        }

        @Override
        public void clear(World world, int x, int y, int z) {
            DemoGeometry.fill(world, Material.DIRT, x - SHAFT_HALF_WIDTH - 1, floorY(world, y) - 1, z + SHAFT_NORTH - 1,
                    x + SHAFT_HALF_WIDTH + 1, y - 2, z + SHAFT_SOUTH + 1);
        }

        @Override
        public DemoSet.Pose actorStart() {
            return ACTOR_RIM;
        }

        @Override
        public DemoSet.Pose camera() {
            return CAMERA_SHAFT;
        }

        @Override
        public boolean followCamera() {
            return true;
        }

        @Override
        public List<DemoSet.Sparring> sparring() {
            return List.of();
        }

        /**
         * The shaft's top course on a site: no stone shows. Each rim cell goes back to the ground that was there, or, on
         * about a quarter of the sides, to shallow water over the lining, so the opening has a ragged edge; around it the
         * trodden wet ground turns to mud and coarse dirt in patches.
         */
        private static void overgrow(World world, int x1, int x2, int z1, int z2, int y, List<Material> rim) {
            int index = 0;
            for (int cx = x1; cx <= x2; cx++) {
                for (int cz = z1; cz <= z2; cz++) {
                    Material was = rim.get(index++);
                    boolean edge = cx == x1 || cx == x2 || cz == z1 || cz == z2;
                    boolean corner = (cx == x1 || cx == x2) && (cz == z1 || cz == z2);
                    if (!edge) {
                        continue;
                    }
                    if (!corner && Math.floorMod(hash(cx, y, cz), 4L) == 0) {
                        world.getBlockAt(cx, y, cz).setType(Material.WATER, false);
                    } else if (was.isSolid()) {
                        world.getBlockAt(cx, y, cz).setType(was, false);
                    }
                }
            }
            for (int cx = x1 - 1; cx <= x2 + 1; cx++) {
                for (int cz = z1 - 1; cz <= z2 + 1; cz++) {
                    boolean outer = cx == x1 - 1 || cx == x2 + 1 || cz == z1 - 1 || cz == z2 + 1;
                    Block ground = world.getBlockAt(cx, y, cz);
                    long roll = Math.floorMod(hash(cx, y + 1, cz), 6L);
                    if (outer && ground.getType() == Material.GRASS_BLOCK && world.getBlockAt(cx, y + 1, cz).getType().isAir() && roll < 3) {
                        ground.setType(roll == 0 ? Material.MUD : Material.COARSE_DIRT, false);
                    }
                }
            }
        }

        /** On a site the lining is an old flooded well of mossy stone and cobble, not a prismarine tank. */
        private static void weather(World world, int x1, int y1, int z1, int x2, int y2, int z2) {
            for (int cx = x1; cx <= x2; cx++) {
                for (int cy = y1; cy <= y2; cy++) {
                    for (int cz = z1; cz <= z2; cz++) {
                        world.getBlockAt(cx, cy, cz).setType(SHAFT_STONE[(int) Math.floorMod(hash(cx, cy, cz), (long) SHAFT_STONE.length)], false);
                    }
                }
            }
        }

        private static int floorY(World world, int originY) {
            int floor = Math.min(originY - SHAFT_MIN_DEPTH, world.getSeaLevel() - SHAFT_FLOOR_BELOW_SEA);
            if (originY - floor > SHAFT_MAX_DEPTH) {
                throw new IllegalStateException("Sea level " + world.getSeaLevel() + " of " + world.getName() + " needs a shaft floor at y "
                        + floor + ", " + (originY - floor) + " blocks below the plate at y " + originY + "; the limit is " + SHAFT_MAX_DEPTH);
            }
            return floor;
        }
    }
}
