package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Campfire;

public final class CraftingSets implements DemoSetProvider {
    private static final int STATION_NORTH = 1;
    private static final int PAD_HALF_WIDTH = 2;
    private static final int PAD_NEAR_NORTH = 1;
    private static final int PAD_FAR_NORTH = 3;
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose CAMERA_BENCH = new DemoSet.Pose(3.5, 2.7, -2.5, 50.2f, 22.3f);
    private static final DemoSet.Pose CAMERA_CAMPFIRE = new DemoSet.Pose(3.5, 2.7, -2.5, 50.2f, 23.5f);
    private static final DemoSet.Pose CAMERA_SALVAGE = new DemoSet.Pose(3.5, 2.4, 0.0, 108.4f, 25.4f);
    private static final DemoSet.Pose CAMERA_OPEN = new DemoSet.Pose(3.0, 2.4, -3.0, 42.8f, 12.3f);
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("crafting-bench", ACTOR_NORTH, CAMERA_BENCH, false, List.of(), CraftingSets::buildBench),
            new SimpleSet("crafting-campfire", ACTOR_NORTH, CAMERA_CAMPFIRE, false, List.of(), CraftingSets::buildCampfire),
            new SimpleSet("crafting-salvage", ACTOR_NORTH, CAMERA_SALVAGE, false, List.of(), CraftingSets::buildSalvage),
            new SimpleSet("crafting-open", ACTOR_NORTH, CAMERA_OPEN, false, List.of(), SimpleSet.OPEN_PLATE)
    );

    @Override
    public String skill() {
        return "crafting";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    private static void buildBench(World world, int x, int y, int z) {
        world.getBlockAt(x, y, z - STATION_NORTH).setType(Material.CRAFTING_TABLE, false);
    }

    private static void buildCampfire(World world, int x, int y, int z) {
        Campfire campfire = (Campfire) Material.CAMPFIRE.createBlockData();
        campfire.setLit(true);
        campfire.setSignalFire(false);
        world.getBlockAt(x, y, z - STATION_NORTH).setBlockData(campfire, false);
    }

    private static void buildSalvage(World world, int x, int y, int z) {
        if (!AgilitySets.natural(world)) {
            DemoGeometry.fill(world, Material.SMOOTH_STONE, x - PAD_HALF_WIDTH, y - 1, z - PAD_FAR_NORTH,
                    x + PAD_HALF_WIDTH, y - 1, z - PAD_NEAR_NORTH);
            return;
        }
        apron(world, x, y, z);
    }

    /**
     * On a site the salvage ground is a worn scrap apron instead of a slab: coarse dirt, gravel, packed mud and the odd
     * cobble in a ragged patch round the drop spots, wider than the plate's pad, laid only over soil.
     */
    private static void apron(World world, int x, int y, int z) {
        List<Material> wear = List.of(Material.COARSE_DIRT, Material.COARSE_DIRT, Material.GRAVEL, Material.COARSE_DIRT,
                Material.PACKED_MUD, Material.GRAVEL, Material.COBBLESTONE, Material.ROOTED_DIRT);
        for (int dx = -PAD_HALF_WIDTH - 1; dx <= PAD_HALF_WIDTH + 1; dx++) {
            for (int dz = -PAD_FAR_NORTH - 1; dz <= 0; dz++) {
                double ex = dx / (PAD_HALF_WIDTH + 0.7);
                double ez = (dz + 2.0) / 2.2;
                double reach = Math.sqrt(ex * ex + ez * ez) + (scatter(x + dx, z + dz) - 0.5) * 0.7;
                if (reach > 1.0) {
                    continue;
                }
                Block ground = world.getBlockAt(x + dx, y - 1, z + dz);
                if (!Tag.DIRT.isTagged(ground.getType())) {
                    continue;
                }
                Block above = world.getBlockAt(x + dx, y, z + dz);
                if (!above.getType().isSolid() && !above.isLiquid()) {
                    Block top = world.getBlockAt(x + dx, y + 1, z + dz);
                    if (top.getType() == above.getType()) {
                        top.setType(Material.AIR, false);
                    }
                    above.setType(Material.AIR, false);
                }
                int pick = (int) (scatter(z + dz * 7, x + dx * 13) * wear.size());
                ground.setType(wear.get(Math.min(wear.size() - 1, pick)), false);
            }
        }
    }

    private static double scatter(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }
}
