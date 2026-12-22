package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

public final class AgilitySets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_ARENA = new DemoSet.Pose(6.5, 2.4, 0.5, 90f, 6f);
    private static final DemoSet.Pose CAMERA_SPARRING = new DemoSet.Pose(10.5, 3.0, -1.0, 90f, 10f);
    /** Follows the runner from behind and to the right, high enough that the road at its feet stays under a sixth of the frame. */
    private static final DemoSet.Pose CAMERA_RUNWAY = new DemoSet.Pose(3.0, 2.0, 4.5, -33.7f, 12.5f);
    /** Above the cliff foot and north of the face, so the edge of the top does not stand between it and the actor. */
    public static final DemoSet.Pose CAMERA_LEDGE = new DemoSet.Pose(14.5, 11.5, -6.0, 65f, 9f);
    private static final int CORRIDOR_HEIGHT = 19;
    private static final int LADDER_HEIGHT = 20;
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("arena", ACTOR_NORTH, CAMERA_ARENA, false, List.of(), SimpleSet.OPEN_PLATE),
            new SimpleSet("runway", ACTOR_NORTH, CAMERA_RUNWAY, true, List.of(), SimpleSet.OPEN_PLATE),
            new SimpleSet("corridor", ACTOR_NORTH, new DemoSet.Pose(1.0, 6.0, 18.5, 180f, -10f), false, List.of(),
                    AgilitySets::buildCorridor),
            new SimpleSet("ladder", new DemoSet.Pose(-3.5, 0, 4.5, 180f, 0f), new DemoSet.Pose(-3.5, 4.5, 13.5, 180f, -8f), false,
                    List.of(), AgilitySets::buildLadder),
            new SimpleSet("ledge", new DemoSet.Pose(0.5, 8, 0.5, 180f, 0f), CAMERA_LEDGE, false, List.of(), AgilitySets::buildLedge),
            new SimpleSet("fence", ACTOR_NORTH, new DemoSet.Pose(10.5, 2.6, -3.0, 90f, 8f), false, List.of(),
                    (world, x, y, z) -> DemoGeometry.fenceRow(world, Material.OAK_FENCE, x - 3, x + 3, y, z - 3)),
            new SimpleSet("pressure", ACTOR_NORTH, new DemoSet.Pose(14.0, 7.0, -14.0, 90f, 22f), false, List.of(),
                    AgilitySets::buildPressure),
            new SimpleSet("sparring", ACTOR_NORTH, CAMERA_SPARRING, false,
                    List.of(new DemoSet.Sparring("ZOMBIE", 0.5, 0, -2.5)), SimpleSet.OPEN_PLATE),
            new SimpleSet("archery", ACTOR_NORTH, new DemoSet.Pose(14.5, 3.4, -5.5, 90f, 6f), false,
                    List.of(new DemoSet.Sparring("SKELETON", 0.5, 0, -12.5)), SimpleSet.OPEN_PLATE)
    );

    @Override
    public String skill() {
        return "agility";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    /**
     * The ladder stands four blocks west and one south of the origin, the actor three blocks south of its foot, so the rock
     * face is a backdrop and not the whole first-person frame: on a site it
     * climbs the rock face west of the mine.
     */
    private static void buildLadder(World world, int x, int y, int z) {
        int lx = x - 4;
        int lz = z + 1;
        if (natural(world)) {
            for (int dy = 0; dy <= LADDER_HEIGHT; dy++) {
                Block behind = world.getBlockAt(lx, y + dy, lz - 1);
                Block cell = world.getBlockAt(lx, y + dy, lz);
                if (!behind.getType().isSolid() || !cell.isPassable()) {
                    break;
                }
                DemoGeometry.ladder(world, lx, y + dy, lz, BlockFace.SOUTH);
            }
            return;
        }
        DemoGeometry.fill(world, Material.STONE_BRICKS, lx, y, lz - 1, lx, y + LADDER_HEIGHT, lz - 1);
        for (int dy = 0; dy <= LADDER_HEIGHT; dy++) {
            DemoGeometry.ladder(world, lx, y + dy, lz, BlockFace.SOUTH);
        }
        DemoGeometry.fill(world, Material.STONE_BRICKS, lx - 1, y, lz, lx - 1, y + 3, lz);
        DemoGeometry.fill(world, Material.STONE_BRICKS, lx + 1, y, lz, lx + 1, y + 3, lz);
        DemoGeometry.fill(world, Material.STONE_BRICKS, lx - 1, y + 3, lz + 1, lx + 1, y + 3, lz + 1);
    }

    /**
     * On a site the walls are rock merged into the hill: no higher than the ground beside them, stepping down outward and
     * toward the open south end like a gorge mouth. The slot between them is open to the sky.
     */
    private static void buildCorridor(World world, int x, int y, int z) {
        if (!natural(world)) {
            DemoGeometry.fill(world, Material.STONE_BRICKS, x - 1, y, z - 4, x - 1, y + CORRIDOR_HEIGHT, z + 4);
            DemoGeometry.fill(world, Material.STONE_BRICKS, x + 2, y, z - 4, x + 2, y + CORRIDOR_HEIGHT, z + 4);
            return;
        }
        for (int dz = -4; dz <= 4; dz++) {
            for (int dx = -4; dx <= 5; dx++) {
                boolean slot = dx == 0 || dx == 1;
                int away = dx < 0 ? -1 - dx : dx - 2;
                int outward = dx < 0 ? dx - 2 : dx + 2;
                int ground = Math.max(groundAbove(world, x + dx, y, z + dz), groundAbove(world, x + outward, y, z + dz));
                int top = Math.min(ground + 1,
                        CORRIDOR_HEIGHT - away * 2 - Math.max(dz, 0) * 3 - (int) Math.round(0.6 + 0.6 * Math.sin(dx * 0.9 + dz * 0.55)));
                for (int dy = -1; dy <= CORRIDOR_HEIGHT + 12; dy++) {
                    Block block = world.getBlockAt(x + dx, y + dy, z + dz);
                    if (slot && dy >= 0) {
                        block.setType(Material.AIR, false);
                    } else if ((slot || dy <= top) && (!block.getType().isSolid() || block.isLiquid())) {
                        block.setType(Math.floorMod(dx * 31 + dy * 17 + dz * 7, 9) == 0 ? Material.ANDESITE : Material.STONE, false);
                    }
                }
            }
        }
    }

    /** Height of the top solid block of a column above {@code y}, scanning down from the top of the corridor's reach. */
    private static int groundAbove(World world, int x, int y, int z) {
        for (int dy = CORRIDOR_HEIGHT + 12; dy >= -1; dy--) {
            Block block = world.getBlockAt(x, y + dy, z);
            if (block.getType().isSolid() && !Tag.LEAVES.isTagged(block.getType()) && !Tag.LOGS.isTagged(block.getType())) {
                return dy;
            }
        }
        return -1;
    }

    /** On a site the cliff is the ledge; the plate gets the brick tower. */
    private static void buildLedge(World world, int x, int y, int z) {
        if (!natural(world)) {
            DemoGeometry.fill(world, Material.STONE_BRICKS, x - 2, y, z, x + 2, y + 7, z + 2);
        }
    }

    /** A natural-stage site; the plate is a flat world. */
    static boolean natural(World world) {
        return world.getWorldType() != WorldType.FLAT;
    }

    private static void buildPressure(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.REDSTONE_LAMP, x - 1, y, z - 26, x + 1, y, z - 2);
        DemoGeometry.fill(world, Material.STONE_PRESSURE_PLATE, x - 1, y + 1, z - 26, x + 1, y + 1, z - 2);
        DemoGeometry.fill(world, Material.SMOOTH_STONE_SLAB, x - 1, y, z - 1, x + 1, y, z - 1);
        DemoGeometry.fill(world, Material.SMOOTH_STONE_SLAB, x - 1, y, z - 27, x + 1, y, z - 27);
    }
}
