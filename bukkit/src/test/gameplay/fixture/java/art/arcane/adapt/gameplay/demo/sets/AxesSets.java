package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Leaves;

public final class AxesSets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final int WOODPILE_Z = -3;
    private static final int TREE_Z = -4;
    private static final int TRUNK_HEIGHT = 5;
    private static final int CANOPY_BOTTOM = 3;
    private static final int CANOPY_TOP = 6;
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("axes-woodpile", ACTOR_NORTH, new DemoSet.Pose(6.5, 3.0, 4.5, 135f, 13.5f), false, List.of(),
                    AxesSets::buildWoodpile),
            new SimpleSet("axes-tree", ACTOR_NORTH, new DemoSet.Pose(10.5, 3.8, -1.5, 90f, 6f), false, List.of(),
                    AxesSets::buildTree),
            new SimpleSet("axes-cleave", ACTOR_NORTH, new DemoSet.Pose(7.5, 3.5, 5.5, 135f, 14f), false,
                    List.of(new DemoSet.Sparring("ZOMBIE", 0.5, 0, -1.5), new DemoSet.Sparring("ZOMBIE", -1.2, 0, -2.2),
                            new DemoSet.Sparring("ZOMBIE", 2.2, 0, -2.2)),
                    SimpleSet.OPEN_PLATE),
            new SimpleSet("axes-smash", ACTOR_NORTH, new DemoSet.Pose(9.5, 6.0, 7.5, 133.4f, 24f), false,
                    List.of(new DemoSet.Sparring("COW", -2.5, 0, -2.5), new DemoSet.Sparring("COW", -0.5, 0, -4.0),
                            new DemoSet.Sparring("COW", 1.5, 0, -4.0), new DemoSet.Sparring("COW", 3.5, 0, -2.5)),
                    SimpleSet.OPEN_PLATE)
    );

    @Override
    public String skill() {
        return "axes";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    /** Six chopping logs two high. On a natural site they lie end on to the actor, as a stacked woodpile does. */
    private static void buildWoodpile(World world, int x, int y, int z) {
        boolean natural = AgilitySets.natural(world);
        Orientable log = (Orientable) Material.OAK_LOG.createBlockData();
        log.setAxis(natural ? Axis.Z : Axis.X);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                world.getBlockAt(x + dx, y + dy, z + WOODPILE_Z).setBlockData(log, false);
            }
        }
        if (natural) {
            stackBehind(world, x, y, z + WOODPILE_Z);
        }
    }

    /**
     * On a natural site the six chopping logs are the front of a stack a woodcutter keeps: one more log at the east end
     * of the bottom course so the face steps down, a back row one longer than the front with its ends out of line and a
     * shorter course on it, a chopping block beside the stack and a log lying in the grass. Nothing is added in front of
     * the front row or above it.
     */
    private static void stackBehind(World world, int x, int y, int front) {
        Orientable log = (Orientable) Material.OAK_LOG.createBlockData();
        log.setAxis(Axis.Z);
        int back = front - 1;
        ground(world, x + 2, y, front);
        world.getBlockAt(x + 2, y, front).setBlockData(log, false);
        for (int dx = -2; dx <= 1; dx++) {
            ground(world, x + dx, y, back);
            world.getBlockAt(x + dx, y, back).setBlockData(dx == -2 ? Material.OAK_WOOD.createBlockData() : log, false);
        }
        for (int dx = -1; dx <= 1; dx++) {
            world.getBlockAt(x + dx, y + 1, back).setBlockData(log, false);
        }
        ground(world, x - 3, y, front + 1);
        world.getBlockAt(x - 3, y, front + 1).setType(Material.STRIPPED_OAK_LOG, false);
        Orientable loose = (Orientable) Material.OAK_LOG.createBlockData();
        loose.setAxis(Axis.X);
        ground(world, x - 3, y, back - 1);
        world.getBlockAt(x - 3, y, back - 1).setBlockData(loose, false);
    }

    /** Makes sure the cell under a stack log is solid ground, so nothing floats where the pad meets the forest floor. */
    private static void ground(World world, int x, int y, int z) {
        Block below = world.getBlockAt(x, y - 1, z);
        if (!below.getType().isSolid()) {
            below.setType(Material.DIRT, false);
        }
    }

    private static void buildTree(World world, int x, int y, int z) {
        Leaves leaves = (Leaves) Material.OAK_LEAVES.createBlockData();
        leaves.setPersistent(true);
        int trunkZ = z + TREE_Z;
        for (int dy = CANOPY_BOTTOM; dy <= CANOPY_TOP; dy++) {
            int radius = dy < TRUNK_HEIGHT ? 2 : 1;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (canopyCorner(dy, radius, dx, dz)) {
                        continue;
                    }
                    Block leaf = world.getBlockAt(x + dx, y + dy, trunkZ + dz);
                    leaf.setBlockData(leaves, false);
                    XpProvenance.clearPlacementRecord(BukkitRefs.block(leaf));
                }
            }
        }
        DemoGeometry.fill(world, Material.OAK_LOG, x, y, trunkZ, x, y + TRUNK_HEIGHT - 1, trunkZ);
        for (int dy = 0; dy < TRUNK_HEIGHT; dy++) {
            XpProvenance.clearPlacementRecord(BukkitRefs.block(world.getBlockAt(x, y + dy, trunkZ)));
        }
    }

    private static boolean canopyCorner(int dy, int radius, int dx, int dz) {
        return Math.abs(dx) == radius && Math.abs(dz) == radius && (radius == 2 || dy == CANOPY_TOP);
    }
}
