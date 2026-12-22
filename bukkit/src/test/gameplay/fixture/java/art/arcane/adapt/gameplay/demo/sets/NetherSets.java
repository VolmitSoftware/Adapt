package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.gameplay.demo.DemoGeometry;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.SimpleSet;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

public final class NetherSets implements DemoSetProvider {
    private static final DemoSet.Pose ACTOR_NORTH = new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
    private static final DemoSet.Pose ACTOR_EAST = new DemoSet.Pose(0.5, 0, 0.5, -90f, 0f);
    private static final DemoSet.Pose CAMERA_SIDE = new DemoSet.Pose(6.5, 2.4, 0.5, 90f, 6f);
    private static final DemoSet.Pose CAMERA_FOLLOW = new DemoSet.Pose(3.0, 2.6, 4.5, -33.7f, 16.5f);
    private static final DemoSet.Pose CAMERA_HEARTH = new DemoSet.Pose(5.5, 2.6, 2.5, 128.7f, 14f);
    private static final DemoSet.Pose CAMERA_BRAWL = new DemoSet.Pose(5.5, 2.8, 3.5, 144f, 14.8f);
    private static final DemoSet.Pose CAMERA_BLAST = new DemoSet.Pose(9.5, 3.0, 0.5, 99.5f, 12.4f);
    private static final DemoSet.Pose CAMERA_BARTER = new DemoSet.Pose(8.5, 4.0, -0.5, 90f, 20.6f);
    private static final DemoSet.Pose CAMERA_RANGE = new DemoSet.Pose(9.5, 3.5, -6.5, 90f, 12.5f);
    private static final DemoSet.Pose CAMERA_STRIDER = new DemoSet.Pose(7.5, 3.5, 1.5, 116.6f, 15.6f);
    private static final DemoSet.Pose CAMERA_WITHER = new DemoSet.Pose(6.5, 2.8, 5.5, 140.7f, 12.7f);
    private static final DemoSet.Pose CAMERA_HARVEST = new DemoSet.Pose(5.5, 2.8, 2.5, 125f, 16.4f);
    private static final DemoSet.Pose CAMERA_FEAST = new DemoSet.Pose(1.5, 2.6, -7.0, 8.1f, 9.6f);
    private static final int PATH_NORTH = 30;
    private static final int POOL_NORTH = 16;
    private static final int TNT_NORTH = 3;
    private static final int BLAST_PAD = 7;
    private static final int RANGE_NORTH = 14;
    private static final int RANGE_HEIGHT = 4;
    private static final long SOUL_SEED = 0x50A1L;
    private static final long QUARRY_SEED = 0x9A44L;
    private static final long MAGMA_SEED = 0x3A6AL;
    private static final long BLAST_SEED = 0xB1A5L;
    private static final long BARTER_SEED = 0xBA27L;
    private static final long SKULL_SEED = 0x5C11L;
    private static final long WITHER_SEED = 0x3172L;
    private static final long FEAST_SEED = 0xFEA5L;
    private static final List<DemoSet> SETS = List.of(
            new SimpleSet("nether-soul", ACTOR_NORTH, CAMERA_FOLLOW, true, List.of(), NetherSets::buildSoulPath),
            new SimpleSet("nether-soulfire", ACTOR_NORTH, CAMERA_SIDE, false, List.of(),
                    (world, x, y, z) -> buildHearth(world, x, y, z, Material.SOUL_SOIL, Material.SOUL_FIRE)),
            new SimpleSet("nether-fire", ACTOR_NORTH, CAMERA_SIDE, false, List.of(),
                    (world, x, y, z) -> buildHearth(world, x, y, z, Material.NETHERRACK, Material.FIRE)),
            new SimpleSet("nether-lava", ACTOR_NORTH, CAMERA_FOLLOW, true, List.of(), NetherSets::buildLavaPool),
            new SimpleSet("nether-quarry", ACTOR_NORTH, CAMERA_SIDE, false, List.of(), NetherSets::buildQuarry),
            new SimpleSet("nether-magma", ACTOR_NORTH, CAMERA_HEARTH, false, List.of(), NetherSets::buildMagmaPad),
            new SimpleSet("nether-brawl", ACTOR_NORTH, CAMERA_BRAWL, false, List.of(new DemoSet.Sparring("PIGLIN", 2.5, 0, -2.0)),
                    (world, x, y, z) -> buildHearth(world, x, y, z, Material.NETHERRACK, Material.FIRE)),
            new SimpleSet("nether-blast", ACTOR_NORTH, CAMERA_BLAST, false, List.of(), NetherSets::buildBlastPad),
            new SimpleSet("nether-barter", ACTOR_NORTH, CAMERA_BARTER, false,
                    List.of(new DemoSet.Sparring("PIGLIN", -1.0, 0, -1.5), new DemoSet.Sparring("PIGLIN", 0.5, 0, -2.0),
                            new DemoSet.Sparring("PIGLIN", 2.0, 0, -1.5)),
                    NetherSets::buildBarterFloor),
            new SimpleSet("nether-skull", ACTOR_NORTH, CAMERA_RANGE, false, List.of(), NetherSets::buildSkullWall),
            new SimpleSet("nether-strider", ACTOR_NORTH, CAMERA_STRIDER, false, List.of(new DemoSet.Sparring("STRIDER", 0.5, 0, -2.5)),
                    NetherSets::buildLavaPool),
            new SimpleSet("nether-wither", ACTOR_EAST, CAMERA_WITHER, false, List.of(), NetherSets::buildWitherBed),
            new SimpleSet("nether-harvest", ACTOR_NORTH, CAMERA_HARVEST, false, List.of(new DemoSet.Sparring("WITHER_SKELETON", 0.5, 0, -2.0)),
                    NetherSets::buildFortressFloor),
            new SimpleSet("nether-feast", ACTOR_NORTH, CAMERA_FEAST, false, List.of(), NetherSets::buildFungusBeds)
    );

    @Override
    public String skill() {
        return "nether";
    }

    @Override
    public List<DemoSet> sets() {
        return SETS;
    }

    private static void buildSoulPath(World world, int x, int y, int z) {
        for (int dz = -PATH_NORTH; dz <= 1; dz++) {
            double half = 1.4 + SiteShaping.noise(SOUL_SEED, dz / 5.0, 0.5) * 1.8;
            for (int dx = -3; dx <= 3; dx++) {
                if (Math.abs(dx) <= 1 || Math.abs(dx) <= half) {
                    world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.SOUL_SOIL, false);
                } else if (SiteShaping.noise(SOUL_SEED ^ 0x11L, dx / 2.0, dz / 2.0) > 0.55) {
                    world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.SOUL_SAND, false);
                }
            }
        }
    }

    /** A fire burning on its own block of fuel two ahead of the actor; the ground around stays as it is. */
    private static void buildHearth(World world, int x, int y, int z, Material base, Material flame) {
        world.getBlockAt(x, y - 1, z - 2).setType(base, false);
        DemoGeometry.fill(world, flame, x, y, z - 2, x, y, z - 2);
    }

    private static void buildLavaPool(World world, int x, int y, int z) {
        for (int dz = -POOL_NORTH - 1; dz <= 0; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                Block rim = world.getBlockAt(x + dx, y - 1, z + dz);
                boolean inside = Math.abs(dx) <= (dz == -1 ? 1 : 2) && dz >= -POOL_NORTH && dz <= -1;
                if (inside) {
                    rim.setType(Material.LAVA, false);
                } else if (rim.getType() != Material.LAVA && !rim.getType().isSolid()) {
                    rim.setType(Material.BLACKSTONE, false);
                }
            }
        }
        for (int dx : new int[] {-3, 3}) {
            if (world.getBlockAt(x + dx, y - 1, z - POOL_NORTH - 1).getType() != Material.LAVA) {
                DemoGeometry.fill(world, Material.BASALT, x + dx, y, z - POOL_NORTH - 1, x + dx, y + 1, z - POOL_NORTH - 1);
            }
        }
    }

    private static void buildQuarry(World world, int x, int y, int z) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -1; dz >= -6; dz--) {
                double lump = SiteShaping.noise(QUARRY_SEED, dx / 2.5, dz / 2.5);
                int top = (int) Math.round(0.6 + (-1 - dz) * 0.55 - Math.max(0, Math.abs(dx) - 2) * 0.7 + (lump - 0.5) * 1.6);
                if (Math.abs(dx) <= 2 && dz >= -3) {
                    top = Math.max(top, 1);
                }
                if (dz == -1) {
                    top = Math.min(top, 1);
                }
                for (int dy = 0; dy <= top; dy++) {
                    Material rock;
                    if (Math.abs(dx) <= 2 && dy <= 1 && dz >= -3) {
                        rock = dz == -1 && SiteShaping.noise(QUARRY_SEED ^ 0xBL, dx * 1.3, dy * 1.3) > 0.72 ? Material.NETHER_QUARTZ_ORE : Material.NETHERRACK;
                    } else if (SiteShaping.noise(QUARRY_SEED ^ 0x7L, dx / 1.5, (dy + dz) / 2.0) > 0.7) {
                        rock = Material.BASALT;
                    } else if (dz <= -3 && SiteShaping.noise(QUARRY_SEED ^ 0x9L, dx * 0.9, dy * 0.9 + dz) > 0.82) {
                        rock = Material.NETHER_QUARTZ_ORE;
                    } else {
                        rock = Material.NETHERRACK;
                    }
                    world.getBlockAt(x + dx, y + dy, z + dz).setType(rock, false);
                }
                if (top >= 0) {
                    footing(world, x + dx, y, z + dz, Material.NETHERRACK);
                }
            }
        }
    }

    /** Fills up to three open cells under a built column, so a set built on rolling ground never stands on air. */
    private static void footing(World world, int x, int y, int z, Material fill) {
        for (int dy = -1; dy >= -3; dy--) {
            Block below = world.getBlockAt(x, y + dy, z);
            if (below.getType().isSolid()) {
                return;
            }
            below.setType(fill, false);
        }
    }

    /** A magma seep in the floor: a ragged blob around the cell two ahead of the actor, netherrack flecks through it. */
    private static void buildMagmaPad(World world, int x, int y, int z) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -5; dz <= -1; dz++) {
                double distance = Math.hypot(dx * 1.15, dz + 2.4);
                double rim = 1.3 + SiteShaping.noise(MAGMA_SEED, dx / 1.1 + 0.3, dz / 1.1 + 0.6) * 1.6;
                boolean heart = dx == 0 && dz >= -3 && dz <= -1 || Math.abs(dx) == 1 && dz == -2;
                if (!heart && distance > rim) {
                    continue;
                }
                boolean fleck = !heart && SiteShaping.noise(MAGMA_SEED ^ 0x5L, dx * 1.9 + 0.2, dz * 1.9 + 0.7) > 0.62;
                world.getBlockAt(x + dx, y - 1, z + dz).setType(fleck ? Material.NETHERRACK : Material.MAGMA_BLOCK, false);
            }
        }
    }

    private static void buildBlastPad(World world, int x, int y, int z) {
        int cz = z - TNT_NORTH;
        for (int dx = -BLAST_PAD - 2; dx <= BLAST_PAD + 2; dx++) {
            for (int dz = -BLAST_PAD - 2; dz <= BLAST_PAD + 2; dz++) {
                double distance = Math.hypot(dx, dz);
                double edge = BLAST_PAD - 0.3 + SiteShaping.noise(BLAST_SEED, dx / 3.0, dz / 3.0) * 1.8;
                if (distance > edge) {
                    continue;
                }
                Material floor;
                double heart = 4.7 + SiteShaping.noise(BLAST_SEED ^ 0x7L, dx / 2.2 + 0.4, dz / 2.2 + 0.2) * 1.4;
                double grain = SiteShaping.noise(BLAST_SEED ^ 0x5L, dx / 1.3, dz / 1.3);
                if (distance <= heart) {
                    floor = SiteShaping.noise(BLAST_SEED ^ 0x3L, dx / 1.7, dz / 1.7) > 0.7 ? Material.CRYING_OBSIDIAN : Material.OBSIDIAN;
                } else if (distance > edge - 1.2 && grain > 0.6) {
                    floor = Material.NETHERRACK;
                } else {
                    floor = grain > 0.62 ? Material.OBSIDIAN : grain > 0.3 ? Material.BLACKSTONE : Material.BASALT;
                }
                world.getBlockAt(x + dx, y - 1, cz + dz).setType(floor, false);
                for (int dy = 0; dy <= 2; dy++) {
                    Block above = world.getBlockAt(x + dx, y + dy, cz + dz);
                    if (!above.getType().isAir()) {
                        above.setType(Material.AIR, false);
                    }
                }
                if (distance <= heart) {
                    world.getBlockAt(x + dx, y - 2, cz + dz).setType(Material.OBSIDIAN, false);
                }
            }
        }
        DemoGeometry.fill(world, Material.TNT, x, y, cz, x, y, cz);
    }

    private static void buildBarterFloor(World world, int x, int y, int z) {
        for (int dx = -3; dx <= 4; dx++) {
            for (int dz = -4; dz <= 0; dz++) {
                boolean core = dx >= -2 && dx <= 3 && dz >= -3 && dz <= -1;
                if (core || SiteShaping.noise(BARTER_SEED, dx / 1.4, dz / 1.4) > 0.6) {
                    world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.BLACKSTONE, false);
                }
            }
        }
        DemoGeometry.fill(world, Material.GILDED_BLACKSTONE, x - 2, y - 1, z - 3, x - 2, y - 1, z - 3);
        DemoGeometry.fill(world, Material.GILDED_BLACKSTONE, x + 3, y - 1, z - 3, x + 3, y - 1, z - 3);
        DemoGeometry.fill(world, Material.GILDED_BLACKSTONE, x + 1, y - 1, z - 4, x + 1, y - 1, z - 4);
    }

    /**
     * A broken stretch of bastion wall half buried in a netherrack bank: polished blackstone bricks with cracked courses
     * and a ragged top across the face the skulls hit, blackstone and netherrack behind it and at its ends.
     */
    private static void buildSkullWall(World world, int x, int y, int z) {
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -RANGE_NORTH; dz >= -RANGE_NORTH - 4; dz--) {
                boolean face = Math.abs(dx) <= 3 && dz >= -RANGE_NORTH - 1;
                double lump = SiteShaping.noise(SKULL_SEED, dx / 3.0, dz / 3.0);
                int top = (int) Math.round(RANGE_HEIGHT + 0.5 - Math.max(0, Math.abs(dx) - 3) * 1.2 + lump * 2.0 + (dz + RANGE_NORTH) * -0.4);
                if (face) {
                    top = Math.max(top, RANGE_HEIGHT);
                }
                for (int dy = 0; dy <= top; dy++) {
                    double grain = SiteShaping.noise(SKULL_SEED ^ 0x5L, dx / 1.4, dy / 1.4 + dz);
                    Material rock;
                    if (face && dy <= RANGE_HEIGHT) {
                        rock = Math.abs(dx) <= 1 || grain < 0.62 ? Material.POLISHED_BLACKSTONE_BRICKS
                                : grain < 0.82 ? Material.CRACKED_POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE;
                    } else if (face || Math.abs(dx) <= 4 && dz >= -RANGE_NORTH - 2) {
                        rock = grain < 0.5 ? Material.BLACKSTONE : Material.NETHERRACK;
                    } else {
                        rock = grain > 0.8 ? Material.BLACKSTONE : Material.NETHERRACK;
                    }
                    world.getBlockAt(x + dx, y + dy, z + dz).setType(rock, false);
                }
                footing(world, x + dx, y, z + dz, Material.NETHERRACK);
            }
        }
    }

    private static void buildWitherBed(World world, int x, int y, int z) {
        for (int dx = 1; dx <= 5; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean core = dx >= 2 && dx <= 4 && Math.abs(dz) <= 1;
                if (core || SiteShaping.noise(WITHER_SEED, dx / 1.3, dz / 1.3) > 0.62) {
                    world.getBlockAt(x + dx, y - 1, z + dz).setType(Material.SOUL_SOIL, false);
                }
            }
        }
        DemoGeometry.fill(world, Material.WITHER_ROSE, x + 2, y, z - 1, x + 4, y, z + 1);
    }

    private static void buildFortressFloor(World world, int x, int y, int z) {
        DemoGeometry.fill(world, Material.NETHER_BRICKS, x - 2, y - 1, z - 4, x + 2, y - 1, z - 1);
    }

    private static void buildFungusBeds(World world, int x, int y, int z) {
        for (int side : new int[] {-1, 1}) {
            Material nylium = side < 0 ? Material.CRIMSON_NYLIUM : Material.WARPED_NYLIUM;
            for (int dx = 1; dx <= 5; dx++) {
                for (int dz = -5; dz <= -1; dz++) {
                    double rim = 1.5 + SiteShaping.noise(FEAST_SEED ^ side, dx / 1.3, dz / 1.3) * 1.6;
                    if (Math.hypot(dx - 3, dz + 3) <= rim) {
                        world.getBlockAt(x + side * dx, y - 1, z + dz).setType(nylium, false);
                    }
                }
            }
        }
        world.getBlockAt(x - 3, y, z - 3).setType(Material.CRIMSON_FUNGUS, false);
        world.getBlockAt(x - 4, y, z - 2).setType(Material.CRIMSON_ROOTS, false);
        world.getBlockAt(x - 2, y, z - 4).setType(Material.CRIMSON_ROOTS, false);
        world.getBlockAt(x - 4, y, z - 4).setType(Material.CRIMSON_ROOTS, false);
        world.getBlockAt(x + 3, y, z - 3).setType(Material.WARPED_FUNGUS, false);
        world.getBlockAt(x + 4, y, z - 2).setType(Material.WARPED_ROOTS, false);
        world.getBlockAt(x + 2, y, z - 4).setType(Material.WARPED_ROOTS, false);
        world.getBlockAt(x + 4, y, z - 4).setType(Material.WARPED_ROOTS, false);
    }
}
