package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BrushableBlock;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.inventory.ItemStack;

public final class DiscoverySets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_RUNWAY = new DemoSet.Pose(3.0, 1.2, 4.5, -33.7f, 12.5f);
    private static final int DIG_WEST = -2;
    private static final int DIG_EAST = 2;
    private static final int DIG_NORTH = -3;
    private static final int DIG_SOUTH = -1;
    private static final int DIG_ROW = -2;
    private static final int DIG_FIRST_X = -1;
    private static final List<Material> DIG_FINDS = List.of(Material.ARCHER_POTTERY_SHERD, Material.PRIZE_POTTERY_SHERD,
            Material.ARMS_UP_POTTERY_SHERD);
    private static final List<Cache> CACHES = List.of(new Cache(Material.CHEST, -4, -9), new Cache(Material.CHEST, 3, -13),
            new Cache(Material.CHEST, 6, -7), new Cache(Material.SPAWNER, -3, -15));
    private static final int VAULT_CENTER_Z = -10;
    private static final int VAULT_FLOOR_HALF = 5;
    private static final int VAULT_FLOOR_DEPTH = 3;
    private static final int VAULT_WALL_INNER = 2;
    private static final int VAULT_WALL_OUTER = 3;
    private static final int VAULT_WALL_HEIGHT = 4;
    private static final int FRONTIER_HALF_WIDTH = 15;
    private static final int FRONTIER_NORTH = -60;
    private static final int FRONTIER_SOUTH = -12;
    private static final int FRONTIER_BELOW = 4;
    private static final int FRONTIER_ABOVE = 8;
    private static final int BIOME_CELL = 4;
    private static final int CHUNK_SHIFT = 4;
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("discovery-dig", ACTOR_NORTH, new DemoSet.Pose(5.5, 2.8, -3.5, 64.3f, 21.7f), false, List.of(),
                    DiscoverySets::buildDig),
            new SimpleSet("discovery-cache", ACTOR_NORTH, new DemoSet.Pose(4.5, 4.0, 5.5, 165.5f, 12.3f), false, List.of(),
                    DiscoverySets::buildCache),
            new SimpleSet("discovery-pasture", ACTOR_NORTH, new DemoSet.Pose(7.0, 3.2, 2.0, 113.3f, 20.2f), false,
                    List.of(new DemoSet.Sparring("COW", -1.0, 0, -1.8), new DemoSet.Sparring("PIG", 2.0, 0, -1.8)),
                    SimpleSet.OPEN_PLATE),
            new SimpleSet("discovery-market", ACTOR_NORTH, new DemoSet.Pose(6.5, 2.4, -0.5, 90f, 8f), false,
                    List.of(new DemoSet.Sparring("VILLAGER", 0.5, 0, -1.5)), SimpleSet.OPEN_PLATE),
            new Vault(),
            new Frontier()
    );

    @Override
    public String skill() {
        return "discovery";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    private static void buildDig(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.SAND, x + DIG_WEST, y - 1, z + DIG_NORTH, x + DIG_EAST, y - 1, z + DIG_SOUTH);
        for (int index = 0; index < DIG_FINDS.size(); index++) {
            Block block = world.getBlockAt(x + DIG_FIRST_X + index, y - 1, z + DIG_ROW);
            block.setType(Material.SUSPICIOUS_SAND, false);
            BrushableBlock brushable = (BrushableBlock) block.getState();
            brushable.setItem(new ItemStack(DIG_FINDS.get(index)));
            brushable.update(true, false);
        }
    }

    /**
     * The hidden caches. On a site each is buried a block deep in a patch of dug earth, the way a player stashes loot,
     * rather than standing on the open ground; the plate keeps them on the surface.
     */
    private static void buildCache(World world, int x, int y, int z) {
        boolean site = AgilitySets.natural(world);
        for (Cache cache : CACHES) {
            BlockData data = cache.block().createBlockData();
            if (data instanceof Directional directional) {
                directional.setFacing(BlockFace.SOUTH);
            }
            int cx = x + cache.dx();
            int cz = z + cache.dz();
            if (!site) {
                world.getBlockAt(cx, y, cz).setBlockData(data, false);
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block ground = world.getBlockAt(cx + dx, y - 1, cz + dz);
                    if ((dx != 0 || dz != 0) && ground.getType().isSolid() && Math.floorMod(cx * 7 + dx * 3 + cz * 5 + dz * 11, 4) != 0) {
                        ground.setType(Math.floorMod(dx + dz + cx, 3) == 0 ? Material.ROOTED_DIRT : Material.COARSE_DIRT, false);
                    }
                }
            }
            world.getBlockAt(cx, y - 1, cz).setBlockData(data, false);
        }
    }

    private static int cellStart(int coordinate) {
        return Math.floorDiv(coordinate, BIOME_CELL) * BIOME_CELL;
    }

    private record Cache(Material block, int dx, int dz) {
    }

    private record BiomeCell(int x, int y, int z, Biome biome) {
    }

    private static final class Vault implements DemoSet {
        private static final DemoSet.Pose CAMERA = new DemoSet.Pose(1.0, 4.5, 3.5, 177.8f, 15.1f);

        @Override
        public String name() {
            return "discovery-vault";
        }

        @Override
        public void build(World world, int x, int y, int z) {
            int center = z + VAULT_CENTER_Z;
            int top = y + VAULT_WALL_HEIGHT - 1;
            DemoGeometry.fill(world, Material.OBSIDIAN, x - VAULT_FLOOR_HALF, y - VAULT_FLOOR_DEPTH, center - VAULT_FLOOR_HALF,
                    x + VAULT_FLOOR_HALF, y - 1, center + VAULT_FLOOR_HALF);
            DemoGeometry.fill(world, Material.OBSIDIAN, x - VAULT_WALL_OUTER, y, center - VAULT_WALL_OUTER,
                    x - VAULT_WALL_INNER, top, center + VAULT_WALL_OUTER);
            DemoGeometry.fill(world, Material.OBSIDIAN, x + VAULT_WALL_INNER, y, center - VAULT_WALL_OUTER,
                    x + VAULT_WALL_OUTER, top, center + VAULT_WALL_OUTER);
            DemoGeometry.fill(world, Material.OBSIDIAN, x - VAULT_WALL_OUTER, y, center - VAULT_WALL_OUTER,
                    x + VAULT_WALL_OUTER, top, center - VAULT_WALL_INNER);
            if (SeaborneSets.onSite(world)) {
                ruin(world, x, y, center, top);
            }
        }

        /**
         * On a natural site the black box becomes a ruined portal: crying obsidian in the walls, a crown that has fallen
         * away toward the open south end so the side walls step down from the north wall, moss on the broken tops, and
         * the outer floor gone to netherrack and old stone brick with a ragged edge. The floor inside the walls stays
         * obsidian, so the vault still stands on the hardest ground.
         */
        private static void ruin(World world, int x, int y, int center, int top) {
            for (int cx = x - VAULT_WALL_OUTER; cx <= x + VAULT_WALL_OUTER; cx++) {
                for (int cz = center - VAULT_WALL_OUTER; cz <= center + VAULT_WALL_OUTER; cz++) {
                    int crown = top - (cz - center + VAULT_WALL_OUTER) / 3 - (roll(cx, top, cz, 12) < 4 ? 1 : 0);
                    for (int cy = y; cy <= top; cy++) {
                        Block block = world.getBlockAt(cx, cy, cz);
                        if (block.getType() != Material.OBSIDIAN) {
                            continue;
                        }
                        int roll = roll(cx, cy, cz, 12);
                        if (cy > crown || cy == crown && roll < 3) {
                            block.setType(Material.AIR, false);
                        } else if (roll >= 10) {
                            block.setType(Material.CRYING_OBSIDIAN, false);
                        }
                    }
                    for (int cy = top; cy >= y; cy--) {
                        Block block = world.getBlockAt(cx, cy, cz);
                        if (block.getType() == Material.OBSIDIAN || block.getType() == Material.CRYING_OBSIDIAN) {
                            Block above = block.getRelative(0, 1, 0);
                            if (above.getType().isAir() && roll(cx, cy + 1, cz, 3) == 0) {
                                above.setType(Material.MOSS_CARPET, false);
                            }
                            break;
                        }
                    }
                }
            }
            for (int cx = x - VAULT_FLOOR_HALF; cx <= x + VAULT_FLOOR_HALF; cx++) {
                for (int cz = center - VAULT_FLOOR_HALF; cz <= center + VAULT_FLOOR_HALF; cz++) {
                    int ring = Math.max(Math.abs(cx - x), Math.abs(cz - center));
                    if (ring <= VAULT_WALL_OUTER) {
                        continue;
                    }
                    int roll = roll(cx, y - 1, cz, 12);
                    Material floor = ring == VAULT_FLOOR_HALF && roll < 5 ? Material.GRASS_BLOCK
                            : roll < 5 ? Material.NETHERRACK : roll < 8 ? Material.OBSIDIAN
                            : roll < 10 ? Material.MOSSY_STONE_BRICKS : Material.CRACKED_STONE_BRICKS;
                    world.getBlockAt(cx, y - 1, cz).setType(floor, false);
                }
            }
            bury(world, x, y, center, top);
        }

        /**
         * Half buries the ruin: soil banked against the west, north and east walls up to half their height and falling
         * away over four columns with a ragged foot, grass and ferns on the bank, vines down the faces that still show,
         * and fallen obsidian and brick half sunk in the turf around. The open south end, the way in, stays clear.
         */
        private static void bury(World world, int x, int y, int center, int top) {
            int reach = 4;
            for (int cx = x - VAULT_WALL_OUTER - reach; cx <= x + VAULT_WALL_OUTER + reach; cx++) {
                for (int cz = center - VAULT_WALL_OUTER - reach; cz <= center + VAULT_WALL_OUTER + reach; cz++) {
                    int ring = Math.max(Math.abs(cx - x), Math.abs(cz - center));
                    boolean approach = cz > center + 1 && Math.abs(cx - x) <= VAULT_WALL_OUTER + 1;
                    if (ring <= VAULT_WALL_OUTER || approach) {
                        continue;
                    }
                    double out = ring - VAULT_WALL_OUTER - 0.5 + roll(cx, y, cz, 10) / 10.0;
                    if (cz > center) {
                        out += (cz - center) * 0.6;
                    }
                    int bank = y + 1 - (int) Math.floor(out * 0.75);
                    int ground = y - 1;
                    while (ground < top + 2 && world.getBlockAt(cx, ground + 1, cz).getType().isSolid()) {
                        ground++;
                    }
                    if (bank <= ground) {
                        continue;
                    }
                    for (int cy = ground + 1; cy <= bank; cy++) {
                        world.getBlockAt(cx, cy, cz).setType(cy == bank ? Material.GRASS_BLOCK : Material.DIRT, false);
                    }
                    if (world.getBlockAt(cx, ground, cz).getType() == Material.GRASS_BLOCK) {
                        world.getBlockAt(cx, ground, cz).setType(Material.DIRT, false);
                    }
                    Block above = world.getBlockAt(cx, bank + 1, cz);
                    int plant = roll(cx, bank + 1, cz, 10);
                    if (above.getType().isAir() && plant < 4) {
                        above.setType(plant == 0 ? Material.FERN : Material.SHORT_GRASS, false);
                    }
                }
            }
            for (int cy = y; cy <= top; cy++) {
                for (int cz = center - VAULT_WALL_OUTER; cz <= center + VAULT_WALL_OUTER; cz++) {
                    vine(world, x - VAULT_WALL_OUTER - 1, cy, cz, "east");
                    vine(world, x + VAULT_WALL_OUTER + 1, cy, cz, "west");
                }
                for (int cx = x - VAULT_WALL_OUTER; cx <= x + VAULT_WALL_OUTER; cx++) {
                    vine(world, cx, cy, center - VAULT_WALL_OUTER - 1, "south");
                }
            }
            int[][] rubble = {{-6, -1}, {5, 2}, {-2, 5}, {6, -5}, {-5, -6}, {3, 6}, {-7, 3}};
            for (int index = 0; index < rubble.length; index++) {
                int cx = x + rubble[index][0];
                int cz = center + rubble[index][1];
                int ground = y + 2;
                while (ground > y - 4 && !world.getBlockAt(cx, ground, cz).getType().isSolid()) {
                    ground--;
                }
                Material stone = index % 3 == 0 ? Material.CRYING_OBSIDIAN : index % 3 == 1 ? Material.OBSIDIAN : Material.CRACKED_STONE_BRICKS;
                world.getBlockAt(cx, ground, cz).setType(stone, false);
                if (index % 2 == 0) {
                    world.getBlockAt(cx, ground + 1, cz).setType(Material.MOSS_CARPET, false);
                }
            }
        }

        /** A vine on the face of the wall block beside (x, y, z) when that face shows above the bank. */
        private static void vine(World world, int x, int y, int z, String face) {
            Block cell = world.getBlockAt(x, y, z);
            int dx = face.equals("east") ? 1 : face.equals("west") ? -1 : 0;
            int dz = face.equals("south") ? 1 : 0;
            Material wall = world.getBlockAt(x + dx, y, z + dz).getType();
            if (!cell.getType().isAir() || wall != Material.OBSIDIAN && wall != Material.CRYING_OBSIDIAN || roll(x, y, z, 7) >= 2) {
                return;
            }
            cell.setBlockData(Material.VINE.createBlockData("[" + face + "=true]"), false);
        }

        private static int roll(int x, int y, int z, int sides) {
            long hash = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
            hash ^= hash >>> 29;
            hash *= 0xBF58476D1CE4E5B9L;
            return (int) Math.floorMod(hash ^ hash >>> 32, (long) sides);
        }

        @Override
        public void clear(World world, int x, int y, int z) {
            int center = z + VAULT_CENTER_Z;
            DemoGeometry.fill(world, Material.DIRT, x - VAULT_FLOOR_HALF, y - VAULT_FLOOR_DEPTH, center - VAULT_FLOOR_HALF,
                    x + VAULT_FLOOR_HALF, y - 2, center + VAULT_FLOOR_HALF);
        }

        @Override
        public DemoSet.Pose actorStart() {
            return ACTOR_NORTH;
        }

        @Override
        public DemoSet.Pose camera() {
            return CAMERA;
        }

        @Override
        public List<DemoSet.Sparring> sparring() {
            return List.of();
        }
    }

    private static final class Frontier implements DemoSet {
        private final List<BiomeCell> original = new ArrayList<>();

        @Override
        public String name() {
            return "discovery-frontier";
        }

        @Override
        public void build(World world, int x, int y, int z) {
            restore(world);
            for (int cellX = cellStart(x - FRONTIER_HALF_WIDTH); cellX <= x + FRONTIER_HALF_WIDTH; cellX += BIOME_CELL) {
                for (int cellY = cellStart(y - FRONTIER_BELOW); cellY <= y + FRONTIER_ABOVE; cellY += BIOME_CELL) {
                    for (int cellZ = cellStart(z + FRONTIER_NORTH); cellZ <= z + FRONTIER_SOUTH; cellZ += BIOME_CELL) {
                        original.add(new BiomeCell(cellX, cellY, cellZ, world.getBiome(cellX, cellY, cellZ)));
                        world.setBiome(cellX, cellY, cellZ, Biome.BADLANDS);
                    }
                }
            }
            refresh(world, x, z);
        }

        @Override
        public void clear(World world, int x, int y, int z) {
            restore(world);
            refresh(world, x, z);
        }

        @Override
        public DemoSet.Pose actorStart() {
            return ACTOR_NORTH;
        }

        @Override
        public DemoSet.Pose camera() {
            return CAMERA_RUNWAY;
        }

        @Override
        public boolean followCamera() {
            return true;
        }

        @Override
        public List<DemoSet.Sparring> sparring() {
            return List.of();
        }

        private void restore(World world) {
            for (BiomeCell cell : original) {
                world.setBiome(cell.x(), cell.y(), cell.z(), cell.biome());
            }
            original.clear();
        }

        private static void refresh(World world, int x, int z) {
            int westChunk = (x - FRONTIER_HALF_WIDTH - BIOME_CELL) >> CHUNK_SHIFT;
            int eastChunk = (x + FRONTIER_HALF_WIDTH + BIOME_CELL) >> CHUNK_SHIFT;
            int northChunk = (z + FRONTIER_NORTH - BIOME_CELL) >> CHUNK_SHIFT;
            int southChunk = (z + FRONTIER_SOUTH + BIOME_CELL) >> CHUNK_SHIFT;
            for (int chunkX = westChunk; chunkX <= eastChunk; chunkX++) {
                for (int chunkZ = northChunk; chunkZ <= southChunk; chunkZ++) {
                    world.refreshChunk(chunkX, chunkZ);
                }
            }
        }
    }
}
