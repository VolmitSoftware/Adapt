package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.data.Rotatable;
import org.bukkit.entity.EntityType;

public final class PickaxeSets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final int SPAWNER_DELAY = 12000;
    private static final Set<Material> FACE_ROCK = Set.of(Material.STONE, Material.ANDESITE, Material.TUFF, Material.DIORITE,
            Material.GRANITE);
    private static final List<Cell> QUARRY_ORES = List.of(
            new Cell(-2, 1, -4, Material.IRON_ORE),
            new Cell(0, 2, -4, Material.DIAMOND_ORE),
            new Cell(2, 1, -3, Material.GOLD_ORE),
            new Cell(1, 1, -5, Material.EMERALD_ORE),
            new Cell(-1, 2, -5, Material.REDSTONE_ORE),
            new Cell(-1, 1, -3, Material.LAPIS_ORE),
            new Cell(2, 2, -5, Material.COPPER_ORE),
            new Cell(0, 1, -5, Material.COAL_ORE)
    );
    private static final List<Cell> DIAMOND_VEIN = List.of(
            new Cell(-2, 0, -3, Material.DIAMOND_ORE),
            new Cell(-2, 1, -3, Material.DIAMOND_ORE),
            new Cell(-1, 1, -3, Material.DIAMOND_ORE),
            new Cell(0, 1, -3, Material.DIAMOND_ORE),
            new Cell(0, 2, -3, Material.DIAMOND_ORE),
            new Cell(1, 2, -3, Material.DIAMOND_ORE),
            new Cell(1, 3, -3, Material.DIAMOND_ORE),
            new Cell(2, 3, -3, Material.DIAMOND_ORE),
            new Cell(2, 4, -3, Material.DIAMOND_ORE),
            new Cell(0, 2, -4, Material.DIAMOND_ORE),
            new Cell(1, 3, -4, Material.DIAMOND_ORE)
    );
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("pickaxe-orewall", ACTOR_NORTH, new DemoSet.Pose(5.5, 2.8, 2.5, 126.5f, 15.3f), false, List.of(),
                    PickaxeSets::buildOreWall),
            new SimpleSet("pickaxe-deepslate", ACTOR_NORTH, new DemoSet.Pose(5.5, 3.2, 2.5, 126.5f, 12.7f), false, List.of(),
                    PickaxeSets::buildDeepslate),
            new SimpleSet("pickaxe-obsidian", ACTOR_NORTH, new DemoSet.Pose(4.5, 2.6, 2.0, 128.7f, 17.3f), false, List.of(),
                    PickaxeSets::buildObsidian),
            new SimpleSet("pickaxe-trophy", ACTOR_NORTH, new DemoSet.Pose(4.5, 2.4, 1.5, 124.0f, 16.2f), false, List.of(),
                    PickaxeSets::buildTrophy),
            new SimpleSet("pickaxe-spawner", ACTOR_NORTH, new DemoSet.Pose(4.5, 2.4, 1.5, 122.0f, 20.9f), false, List.of(),
                    PickaxeSets::buildSpawner),
            new SimpleSet("pickaxe-quarry", ACTOR_NORTH, new DemoSet.Pose(7.5, 4.5, 4.0, 135.0f, 16.9f), false, List.of(),
                    PickaxeSets::buildQuarry),
            new SimpleSet("pickaxe-floor", ACTOR_NORTH, new DemoSet.Pose(5.0, 3.4, 2.0, 125.4f, 31.6f), false, List.of(),
                    (world, x, y, z) -> rock(world, x - 1, y - 1, z - 3, x + 1, y - 1, z - 1)),
            new SimpleSet("pickaxe-stonewall", ACTOR_NORTH, new DemoSet.Pose(6.5, 3.2, 3.0, 126.9f, 10.6f), false, List.of(),
                    (world, x, y, z) -> rock(world, x - 3, y, z - 4, x + 3, y + 4, z - 3)),
            new SimpleSet("pickaxe-vein", ACTOR_NORTH, new DemoSet.Pose(6.5, 3.2, 3.0, 129.8f, 10.2f), false, List.of(),
                    PickaxeSets::buildVein),
            new SimpleSet("pickaxe-tunnel", ACTOR_NORTH, new DemoSet.Pose(2.5, 3.5, 5.5, 166.8f, 14.8f), false, List.of(),
                    PickaxeSets::buildTunnel)
    );

    @Override
    public String skill() {
        return "pickaxe";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    private static void buildOreWall(World world, int x, int y, int z) {
        rock(world, x - 2, y, z - 3, x + 2, y + 2, z - 2);
        world.getBlockAt(x - 1, y + 1, z - 2).setType(Material.IRON_ORE, false);
        world.getBlockAt(x, y + 1, z - 2).setType(Material.GOLD_ORE, false);
        world.getBlockAt(x + 1, y + 1, z - 2).setType(Material.COPPER_ORE, false);
        halo(world, x - 1, y + 1, z - 2, x + 1, y + 1, z - 2);
        rim(world, x, y, z - 2, 3.4, 3.2);
    }

    /** The obsidian block; in a natural face the rock round it swells forward so the obsidian sits in a bulge, not on it. */
    private static void buildObsidian(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.OBSIDIAN, x - 1, y, z - 3, x + 1, y + 1, z - 2);
        halo(world, x - 1, y, z - 3, x + 1, y + 1, z - 3);
        rim(world, x, y, z - 2, 2.6, 2.6);
    }

    /**
     * The tunnel plug: plain stone on the plate. In a natural drive it is the hill's own rock, bedded stone with bands of
     * andesite and tuff and the odd cobble, so the blocked drive reads as unbroken rock.
     */
    private static void buildTunnel(World world, int x, int y, int z) {
        if (!AgilitySets.natural(world)) {
            DemoGeometry.fill(world, Material.STONE, x - 2, y, z - 9, x + 2, y + 3, z - 2);
            return;
        }
        for (int dz = -9; dz <= -2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = 0; dy <= 3; dy++) {
                    world.getBlockAt(x + dx, y + dy, z + dz).setType(bedded(x + dx, y + dy, z + dz), false);
                }
            }
        }
    }

    private static void buildTrophy(World world, int x, int y, int z) {
        world.getBlockAt(x, y, z - 2).setType(Material.CHISELED_STONE_BRICKS, false);
        Block head = world.getBlockAt(x, y + 1, z - 2);
        Rotatable data = (Rotatable) Material.DRAGON_HEAD.createBlockData();
        data.setRotation(BlockFace.SOUTH);
        head.setBlockData(data, false);
        XpProvenance.clearPlacementRecord(BukkitRefs.block(head));
    }

    private static void buildSpawner(World world, int x, int y, int z) {
        Block block = world.getBlockAt(x, y, z - 2);
        block.setType(Material.SPAWNER, false);
        CreatureSpawner spawner = (CreatureSpawner) block.getState();
        spawner.setSpawnedType(EntityType.ZOMBIE);
        spawner.setDelay(SPAWNER_DELAY);
        spawner.update(true, false);
    }

    private static void buildQuarry(World world, int x, int y, int z) {
        rock(world, x - 3, y, z - 6, x + 3, y + 3, z - 2);
        place(world, x, y, z, QUARRY_ORES);
        for (Cell cell : QUARRY_ORES) {
            halo(world, x + cell.dx(), y + cell.dy(), z + cell.dz(), x + cell.dx(), y + cell.dy(), z + cell.dz());
        }
        rim(world, x, y, z - 2, 4.4, 4.0);
    }

    private static void buildVein(World world, int x, int y, int z) {
        rock(world, x - 3, y, z - 4, x + 3, y + 4, z - 3);
        place(world, x, y, z, DIAMOND_VEIN);
        for (Cell cell : DIAMOND_VEIN) {
            halo(world, x + cell.dx(), y + cell.dy(), z + cell.dz(), x + cell.dx(), y + cell.dy(), z + cell.dz());
        }
    }

    /**
     * The deepslate seam: on the plate a 5 x 5 x 2 block. In a natural face the back layer is a rounded lens fading
     * through cobbled deepslate and tuff into the face, and the front layer bulges out only where a smaller outline
     * reaches, so it reads as a dark lens in the rock.
     */
    private static void buildDeepslate(World world, int x, int y, int z) {
        if (!AgilitySets.natural(world)) {
            DemoGeometry.fill(world, Material.DEEPSLATE, x - 2, y, z - 3, x + 2, y + 4, z - 2);
            return;
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -1; dy <= 5; dy++) {
                double ex = dx / 2.6;
                double ey = (dy - 2.0) / 2.6;
                double reach = ex * ex + ey * ey;
                boolean core = Math.abs(dx) <= 2 && dy >= 0 && dy <= 4 && reach <= 1.0;
                Block block = world.getBlockAt(x + dx, y + dy, z - 3);
                if (core) {
                    block.setType(Material.DEEPSLATE, false);
                } else if (reach <= 1.45 && FACE_ROCK.contains(block.getType())) {
                    block.setType(((x + dx) * 7 + (y + dy) * 3) % 3 == 0 ? Material.TUFF : Material.COBBLED_DEEPSLATE, false);
                }
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                double ex = dx / 2.6;
                double ey = (dy - 1.6) / 2.4;
                if (ex * ex + ey * ey <= 1.0) {
                    world.getBlockAt(x + dx, y + dy, z - 2).setType(Material.DEEPSLATE, false);
                }
            }
        }
    }

    /**
     * Rock for a set prop. On the plate it is plain stone. In a natural face every cell that is already rock stays as it
     * is, so the prop keeps the strata of the face, and any open cell takes the rock behind it (to the north), or stone.
     */
    private static void rock(World world, int x1, int y1, int z1, int x2, int y2, int z2) {
        if (!AgilitySets.natural(world)) {
            DemoGeometry.fill(world, Material.STONE, x1, y1, z1, x2, y2, z2);
            return;
        }
        for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (FACE_ROCK.contains(block.getType())) {
                        continue;
                    }
                    Material behind = world.getBlockAt(x, y, z - 1).getType();
                    block.setType(FACE_ROCK.contains(behind) ? behind : Material.STONE, false);
                }
            }
        }
    }

    /**
     * In a natural face, the plain stone on the face plane next to the given cells turns to tuff or andesite, so ore and
     * obsidian sit in altered rock the way they do in the wild. On the plate nothing changes.
     */
    private static void halo(World world, int x1, int y1, int z1, int x2, int y2, int z2) {
        if (!AgilitySets.natural(world)) {
            return;
        }
        for (int x = x1 - 1; x <= x2 + 1; x++) {
            for (int y = y1 - 1; y <= y2 + 1; y++) {
                for (int z = z1; z <= z2; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() == Material.STONE && Math.floorMod(x * 5 + y * 11 + z * 3, 4) != 0) {
                        block.setType(Math.floorMod(x + y * 2, 3) == 0 ? Material.ANDESITE : Material.TUFF, false);
                    }
                }
            }
        }
    }

    /**
     * In a natural face, open cells on the plane {@code z} inside a rounded outline centred above (x, y) fill with the
     * face's rock, so a prop standing proud of the face sits in a swelling of the rock instead of on its surface. The
     * outline is a half ellipse {@code rx} wide and {@code ry} high from y. On the plate nothing changes.
     */
    private static void rim(World world, int x, int y, int z, double rx, double ry) {
        if (!AgilitySets.natural(world)) {
            return;
        }
        for (int dx = (int) -Math.floor(rx); dx <= Math.floor(rx); dx++) {
            for (int dy = 0; dy <= Math.floor(ry); dy++) {
                double ex = dx / rx;
                double ey = dy / ry;
                Block block = world.getBlockAt(x + dx, y + dy, z);
                if (ex * ex + ey * ey > 1.0 || block.getType().isSolid()) {
                    continue;
                }
                Material behind = world.getBlockAt(x + dx, y + dy, z - 1).getType();
                block.setType(FACE_ROCK.contains(behind) ? behind : bedded(x + dx, y + dy, z), false);
            }
        }
    }

    /** Bedded rock for a natural fill: stone with andesite and tuff in bands that tilt across x, and the odd cobble. */
    private static Material bedded(int x, int y, int z) {
        int band = Math.floorMod(y * 2 + Math.floorDiv(x, 3) + Math.floorDiv(z, 4), 7);
        if (Math.floorMod(x * 31 + y * 17 + z * 13, 23) == 0) {
            return Material.COBBLESTONE;
        }
        return band == 2 ? Material.ANDESITE : band == 5 ? Material.TUFF : Material.STONE;
    }

    private static void place(World world, int x, int y, int z, List<Cell> cells) {
        for (Cell cell : cells) {
            world.getBlockAt(x + cell.dx(), y + cell.dy(), z + cell.dz()).setType(cell.material(), false);
        }
    }

    private record Cell(int dx, int dy, int dz, Material material) {
    }
}
