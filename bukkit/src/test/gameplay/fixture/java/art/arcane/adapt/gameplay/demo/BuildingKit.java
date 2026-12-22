package art.arcane.adapt.gameplay.demo;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;

/**
 * Small buildings and prop clusters that differ from site to site. A building's wood and roof come from its world
 * ordinal ({@link NaturalPlan#building}), its walls from the site's style, its footprint, height and wear from the seed;
 * a prop cluster from its ordinal ({@link NaturalPlan#cluster}). Take ordinals with {@link NaturalPlan#ordinal} and the
 * site's index from {@link SiteShaping#siteIndex}, so no two sites share a building or a cluster.
 */
public final class BuildingKit {
    /** The woods, in {@link NaturalPlan#building} order. */
    public static final List<String> WOODS = List.of("OAK", "SPRUCE", "BIRCH", "DARK_OAK", "ACACIA", "JUNGLE", "MANGROVE", "CHERRY");

    /** Wall styles: what the lower course, the frame and the infill are made of. */
    public enum Style {
        /** Log corner posts and plank infill on a cobblestone sill. */
        TIMBER,
        /** Cobblestone up to the window sill, planks above. */
        FIELDSTONE,
        /** Mud brick infill in a log frame. */
        MUD,
        /** Stone brick walls, mossy and cracked with wear. */
        MASONRY
    }

    private final SiteShaping shape;

    public BuildingKit(SiteShaping shape) {
        this.shape = shape;
    }

    /** The blocks of one wood. */
    public record Wood(Material log, Material stripped, Material planks, Material stairs, Material slab, Material fence, Material door,
            Material trapdoor) {
        public static Wood of(int index) {
            String name = WOODS.get(Math.floorMod(index, WOODS.size()));
            return new Wood(Material.valueOf(name + "_LOG"), Material.valueOf("STRIPPED_" + name + "_LOG"), Material.valueOf(name + "_PLANKS"),
                    Material.valueOf(name + "_STAIRS"), Material.valueOf(name + "_SLAB"), Material.valueOf(name + "_FENCE"),
                    Material.valueOf(name + "_DOOR"), Material.valueOf(name + "_TRAPDOOR"));
        }
    }

    /**
     * Builds the building with its floor at relative {@code floorY}: a plank floor on a foundation down to the ground,
     * walls of the style with the door in the middle of the {@code front} side and shuttered windows on the others, the
     * roof, and wear (moss, cracks, stripped boards, grass at the foot) at the building's wear. Returns the outer wall rect.
     */
    public DemoSite.Rect build(NaturalPlan.Building building, int floorY, BlockFace front, Style style) {
        DemoSite.Rect walls = building.footprint();
        Wood wood = Wood.of(building.wood());
        int top = floorY + building.wallHeight() - 1;
        long seed = shape.seed() ^ walls.hashCode();
        for (int x = walls.x1(); x <= walls.x2(); x++) {
            for (int z = walls.z1(); z <= walls.z2(); z++) {
                int ground = shape.ground(x, z);
                for (int y = ground + 1; y < floorY - 1; y++) {
                    shape.set(x, y, z, Material.COBBLESTONE);
                }
                for (int y = floorY; y <= top + 6; y++) {
                    shape.set(x, y, z, Material.AIR);
                }
                boolean edge = x == walls.x1() || x == walls.x2() || z == walls.z1() || z == walls.z2();
                shape.set(x, floorY - 1, z, edge ? Material.COBBLESTONE.createBlockData() : wood.planks().createBlockData());
            }
        }
        for (int y = floorY; y <= top; y++) {
            for (int x = walls.x1(); x <= walls.x2(); x++) {
                for (int z = walls.z1(); z <= walls.z2(); z++) {
                    boolean xEdge = x == walls.x1() || x == walls.x2();
                    boolean zEdge = z == walls.z1() || z == walls.z2();
                    if (!xEdge && !zEdge) {
                        continue;
                    }
                    shape.set(x, y, z, wall(style, wood, xEdge && zEdge, y - floorY, building.wear(), seed, x, y, z));
                }
            }
        }
        openings(walls, floorY, front, wood);
        roof(building.roof(), walls, 1, top, wood, wall(style, wood, false, 3, 0.0, seed, 0, 0, 0));
        weather(walls, floorY, top, building.wear(), seed);
        return walls;
    }

    private static BlockData wall(Style style, Wood wood, boolean corner, int level, double wear, long seed, int x, int y, int z) {
        double roll = NaturalPlan.hash(seed ^ y, x, z);
        if (corner && style != Style.MASONRY) {
            return axis(wood.log(), org.bukkit.Axis.Y);
        }
        return switch (style) {
            case TIMBER -> level == 0 ? (roll < wear * 0.6 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE).createBlockData()
                    : (roll < wear * 0.3 ? wood.stripped() : wood.planks()).createBlockData();
            case FIELDSTONE -> level <= 1 ? (roll < wear * 0.6 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE).createBlockData()
                    : wood.planks().createBlockData();
            case MUD -> level == 0 ? Material.PACKED_MUD.createBlockData() : Material.MUD_BRICKS.createBlockData();
            case MASONRY -> (roll < wear * 0.35 ? Material.MOSSY_STONE_BRICKS : roll < wear * 0.6 ? Material.CRACKED_STONE_BRICKS
                    : Material.STONE_BRICKS).createBlockData();
        };
    }

    private void openings(DemoSite.Rect walls, int floorY, BlockFace front, Wood wood) {
        int midX = (walls.x1() + walls.x2()) / 2;
        int midZ = (walls.z1() + walls.z2()) / 2;
        int doorX = front == BlockFace.EAST ? walls.x2() : front == BlockFace.WEST ? walls.x1() : midX;
        int doorZ = front == BlockFace.SOUTH ? walls.z2() : front == BlockFace.NORTH ? walls.z1() : midZ;
        for (Bisected.Half half : Bisected.Half.values()) {
            Door door = (Door) wood.door().createBlockData();
            door.setFacing(front);
            door.setHalf(half);
            door.setHinge(Door.Hinge.LEFT);
            door.setOpen(false);
            shape.set(doorX, floorY + (half == Bisected.Half.TOP ? 1 : 0), doorZ, door);
        }
        for (BlockFace side : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            if (side == front) {
                continue;
            }
            boolean alongX = side == BlockFace.NORTH || side == BlockFace.SOUTH;
            int span = alongX ? walls.width() : walls.depth();
            if (span < 5) {
                continue;
            }
            int x = alongX ? midX : side == BlockFace.EAST ? walls.x2() : walls.x1();
            int z = alongX ? side == BlockFace.SOUTH ? walls.z2() : walls.z1() : midZ;
            shape.set(x, floorY + 1, z, pane(alongX));
            TrapDoor shutter = (TrapDoor) wood.trapdoor().createBlockData();
            shutter.setFacing(side);
            shutter.setOpen(true);
            shutter.setHalf(Bisected.Half.TOP);
            int outX = x + side.getModX();
            int outZ = z + side.getModZ();
            int sideX = alongX ? 1 : 0;
            int sideZ = alongX ? 0 : 1;
            if (shape.block(outX - sideX, floorY + 1, outZ - sideZ).getType().isAir()) {
                shape.set(outX - sideX, floorY + 1, outZ - sideZ, shutter);
            }
        }
    }

    private static BlockData pane(boolean alongX) {
        MultipleFacing pane = (MultipleFacing) Material.GLASS_PANE.createBlockData();
        pane.setFace(alongX ? BlockFace.EAST : BlockFace.NORTH, true);
        pane.setFace(alongX ? BlockFace.WEST : BlockFace.SOUTH, true);
        return pane;
    }

    private void weather(DemoSite.Rect walls, int floorY, int top, double wear, long seed) {
        DemoSite.Rect around = walls.grow(1);
        for (int x = around.x1(); x <= around.x2(); x++) {
            for (int z = around.z1(); z <= around.z2(); z++) {
                if (walls.contains(x, z) && !(x == walls.x1() || x == walls.x2() || z == walls.z1() || z == walls.z2())) {
                    continue;
                }
                double roll = NaturalPlan.hash(seed ^ 0x5EEDL, x, z);
                if (roll < wear * 0.25 && !walls.contains(x, z)) {
                    int ground = shape.ground(x, z);
                    Block above = shape.block(x, ground + 1, z);
                    if (ground < floorY && above.getType().isAir()) {
                        above.setType(roll < wear * 0.12 ? Material.TALL_GRASS : Material.SHORT_GRASS, false);
                        if (above.getType() == Material.TALL_GRASS) {
                            above.setBlockData(Material.TALL_GRASS.createBlockData("[half=lower]"), false);
                            shape.set(x, ground + 2, z, Material.TALL_GRASS.createBlockData("[half=upper]"));
                        }
                    }
                }
            }
        }
    }

    /**
     * A roof over walls (the outer wall rect) with {@code overhang} columns of eaves, its lowest row at {@code baseY}.
     * Gable ends and lean-to sides are closed with {@code infill} down to the wall top. Shapes: {@link NaturalPlan.Roof}.
     */
    public void roof(NaturalPlan.Roof roof, DemoSite.Rect walls, int overhang, int baseY, Wood wood, BlockData infill) {
        DemoSite.Rect eaves = walls.grow(overhang);
        switch (roof) {
            case GABLE_X -> gable(eaves, walls, baseY, wood, infill, true, 1);
            case GABLE_Z -> gable(eaves, walls, baseY, wood, infill, false, 1);
            case STEEP -> gable(eaves, walls, baseY, wood, infill, walls.width() > walls.depth(), 2);
            case SHED -> shed(eaves, walls, baseY, wood, infill);
            case HIP -> hip(eaves, baseY, wood);
            case FLAT -> flat(eaves, walls, baseY, wood);
        }
    }

    private void gable(DemoSite.Rect eaves, DemoSite.Rect walls, int baseY, Wood wood, BlockData infill, boolean ridgeAlongX, int rise) {
        int low = ridgeAlongX ? eaves.z1() : eaves.x1();
        int high = ridgeAlongX ? eaves.z2() : eaves.x2();
        int from = ridgeAlongX ? eaves.x1() : eaves.z1();
        int to = ridgeAlongX ? eaves.x2() : eaves.z2();
        BlockFace up = ridgeAlongX ? BlockFace.SOUTH : BlockFace.EAST;
        BlockFace down = ridgeAlongX ? BlockFace.NORTH : BlockFace.WEST;
        for (int step = 0; low + step <= high - step; step++) {
            int a = low + step;
            int b = high - step;
            int y = baseY + step * rise;
            for (int along = from; along <= to; along++) {
                if (a == b) {
                    put(ridgeAlongX, along, y, a, slab(wood.slab(), false));
                    continue;
                }
                for (int lift = 0; lift < rise - 1; lift++) {
                    put(ridgeAlongX, along, y + lift, a, wood.planks().createBlockData());
                    put(ridgeAlongX, along, y + lift, b, wood.planks().createBlockData());
                }
                put(ridgeAlongX, along, y + rise - 1, a, stairs(wood.stairs(), up));
                put(ridgeAlongX, along, y + rise - 1, b, stairs(wood.stairs(), down));
                if (a + 1 == b) {
                    put(ridgeAlongX, along, y + rise, a, slab(wood.slab(), false));
                    put(ridgeAlongX, along, y + rise, b, slab(wood.slab(), false));
                }
            }
            int wallFrom = ridgeAlongX ? walls.x1() : walls.z1();
            int wallTo = ridgeAlongX ? walls.x2() : walls.z2();
            for (int across = a + 1; across <= b - 1; across++) {
                for (int lift = 0; lift < rise; lift++) {
                    if (across > (ridgeAlongX ? walls.z1() : walls.x1()) - 1 && across < (ridgeAlongX ? walls.z2() : walls.x2()) + 1) {
                        put(ridgeAlongX, wallFrom, y + lift, across, infill);
                        put(ridgeAlongX, wallTo, y + lift, across, infill);
                    }
                }
            }
        }
    }

    private void put(boolean ridgeAlongX, int along, int y, int across, BlockData data) {
        if (ridgeAlongX) {
            shape.set(along, y, across, data);
        } else {
            shape.set(across, y, along, data);
        }
    }

    /** A lean-to: low over the south eaves, rising half a block per row to the north, side walls closed under it. */
    private void shed(DemoSite.Rect eaves, DemoSite.Rect walls, int baseY, Wood wood, BlockData infill) {
        for (int z = eaves.z2(); z >= eaves.z1(); z--) {
            int row = eaves.z2() - z;
            int y = baseY + row / 2;
            for (int x = eaves.x1(); x <= eaves.x2(); x++) {
                shape.set(x, y, z, row % 2 == 0 ? stairs(wood.stairs(), BlockFace.NORTH) : slab(wood.slab(), true));
            }
            if (z >= walls.z1() && z <= walls.z2()) {
                for (int fill = baseY; fill < y + (row % 2 == 0 ? 0 : 1); fill++) {
                    shape.set(walls.x1(), fill, z, infill);
                    shape.set(walls.x2(), fill, z, infill);
                }
            }
        }
    }

    /** A hip roof: stair rings stepping in from all four eaves, closed with slabs. */
    private void hip(DemoSite.Rect eaves, int baseY, Wood wood) {
        for (int step = 0; ; step++) {
            int x1 = eaves.x1() + step;
            int x2 = eaves.x2() - step;
            int z1 = eaves.z1() + step;
            int z2 = eaves.z2() - step;
            int y = baseY + step;
            if (x1 > x2 || z1 > z2) {
                break;
            }
            if (x2 - x1 < 2 || z2 - z1 < 2) {
                for (int x = x1; x <= x2; x++) {
                    for (int z = z1; z <= z2; z++) {
                        shape.set(x, y, z, slab(wood.slab(), false));
                    }
                }
                break;
            }
            for (int x = x1; x <= x2; x++) {
                shape.set(x, y, z1, stairs(wood.stairs(), BlockFace.SOUTH));
                shape.set(x, y, z2, stairs(wood.stairs(), BlockFace.NORTH));
            }
            for (int z = z1 + 1; z < z2; z++) {
                shape.set(x1, y, z, stairs(wood.stairs(), BlockFace.EAST));
                shape.set(x2, y, z, stairs(wood.stairs(), BlockFace.WEST));
            }
            for (int x = x1 + 1; x < x2; x++) {
                for (int z = z1 + 1; z < z2; z++) {
                    shape.set(x, y, z, wood.planks().createBlockData());
                }
            }
        }
    }

    /** A flat roof: plank deck over the walls, a log rim on the wall line and bottom slabs on the eaves. */
    private void flat(DemoSite.Rect eaves, DemoSite.Rect walls, int baseY, Wood wood) {
        for (int x = eaves.x1(); x <= eaves.x2(); x++) {
            for (int z = eaves.z1(); z <= eaves.z2(); z++) {
                boolean over = walls.contains(x, z);
                boolean rim = over && (x == walls.x1() || x == walls.x2() || z == walls.z1() || z == walls.z2());
                shape.set(x, baseY, z, rim ? axis(wood.log(), x == walls.x1() || x == walls.x2() ? org.bukkit.Axis.Z : org.bukkit.Axis.X)
                        : over ? wood.planks().createBlockData() : slab(wood.slab(), true));
            }
        }
    }

    // ---- props ----

    /** Prop bases, in {@link NaturalPlan#cluster} order. */
    public static final List<String> BASES = List.of("barrels", "log-pile", "hay", "chopping-block", "crates", "stone-pile", "lumber", "firewood");
    /** Prop companions, in {@link NaturalPlan#cluster} order. */
    public static final List<String> COMPANIONS = List.of("potted-plant", "grindstone", "composter", "chest", "cauldron", "beehive", "scarecrow");

    /**
     * Places a prop cluster on the ground: the base at (x, z), the companion two columns to the side of it along
     * {@code facing}'s right hand. Returns the cluster's names, base first.
     */
    public List<String> cluster(NaturalPlan.Cluster cluster, int x, int z, BlockFace facing) {
        BlockFace right = right(facing);
        base(cluster.base(), x, z, facing);
        companion(cluster.companion(), x + right.getModX() * 2, z + right.getModZ() * 2, facing);
        return List.of(BASES.get(cluster.base()), COMPANIONS.get(cluster.companion()));
    }

    private void base(int kind, int x, int z, BlockFace facing) {
        int y = shape.ground(x, z) + 1;
        BlockFace right = right(facing);
        int rx = right.getModX();
        int rz = right.getModZ();
        switch (kind) {
            case 0 -> {
                shape.set(x, y, z, Material.BARREL);
                shape.set(x - rx, y, z - rz, facing(Material.BARREL, BlockFace.UP));
                shape.set(x, y + 1, z, facing(Material.BARREL, facing));
            }
            case 1 -> {
                org.bukkit.Axis axis = rx != 0 ? org.bukkit.Axis.X : org.bukkit.Axis.Z;
                for (int along = -1; along <= 1; along++) {
                    shape.set(x + rx * along, y, z + rz * along, axis(Material.OAK_LOG, axis));
                    if (along < 1) {
                        shape.set(x + rx * along, y + 1, z + rz * along, axis(Material.OAK_LOG, axis));
                    }
                }
            }
            case 2 -> {
                shape.set(x, y, z, axis(Material.HAY_BLOCK, org.bukkit.Axis.Y));
                shape.set(x - rx, y, z - rz, axis(Material.HAY_BLOCK, rx != 0 ? org.bukkit.Axis.X : org.bukkit.Axis.Z));
                shape.set(x, y + 1, z, axis(Material.HAY_BLOCK, org.bukkit.Axis.Y));
            }
            case 3 -> {
                shape.set(x, y, z, axis(Material.STRIPPED_OAK_LOG, org.bukkit.Axis.Y));
                shape.set(x - rx, y, z - rz, axis(Material.OAK_LOG, rx != 0 ? org.bukkit.Axis.Z : org.bukkit.Axis.X));
            }
            case 4 -> {
                shape.set(x, y, z, Material.BARREL);
                shape.set(x - rx, y, z - rz, Material.SPRUCE_PLANKS);
                TrapDoor lid = (TrapDoor) Material.SPRUCE_TRAPDOOR.createBlockData();
                lid.setHalf(Bisected.Half.BOTTOM);
                lid.setFacing(facing);
                shape.set(x - rx, y + 1, z - rz, lid);
            }
            case 5 -> {
                shape.set(x, y, z, Material.MOSSY_COBBLESTONE);
                shape.set(x - rx, y, z - rz, slab(Material.COBBLESTONE_SLAB, false));
                shape.set(x + facing.getModX(), y, z + facing.getModZ(), slab(Material.STONE_SLAB, false));
            }
            case 6 -> {
                for (int along = -1; along <= 1; along++) {
                    shape.set(x + rx * along, y, z + rz * along, slab(Material.SPRUCE_SLAB, false));
                }
                shape.set(x, y, z, Material.SPRUCE_PLANKS);
            }
            default -> {
                org.bukkit.Axis axis = rx != 0 ? org.bukkit.Axis.Z : org.bukkit.Axis.X;
                shape.set(x, y, z, axis(Material.BIRCH_LOG, axis));
                shape.set(x - rx, y, z - rz, axis(Material.BIRCH_LOG, axis));
                shape.set(x, y + 1, z, slab(Material.SPRUCE_SLAB, false));
                shape.set(x - rx, y + 1, z - rz, slab(Material.SPRUCE_SLAB, false));
            }
        }
    }

    private void companion(int kind, int x, int z, BlockFace facing) {
        int y = shape.ground(x, z) + 1;
        switch (kind) {
            case 0 -> shape.set(x, y, z, Material.POTTED_CORNFLOWER);
            case 1 -> shape.set(x, y, z, Material.GRINDSTONE.createBlockData("[face=floor,facing=" + facing.name().toLowerCase(java.util.Locale.ROOT) + "]"));
            case 2 -> shape.set(x, y, z, Material.COMPOSTER.createBlockData("[level=5]"));
            case 3 -> shape.set(x, y, z, facing(Material.CHEST, facing));
            case 4 -> shape.set(x, y, z, Material.WATER_CAULDRON.createBlockData("[level=2]"));
            case 5 -> shape.set(x, y, z, facing(Material.BEEHIVE, facing));
            default -> {
                shape.set(x, y, z, Material.OAK_FENCE);
                shape.set(x, y + 1, z, Material.HAY_BLOCK);
                shape.set(x, y + 2, z, facing(Material.CARVED_PUMPKIN, facing));
            }
        }
    }

    private static BlockFace right(BlockFace facing) {
        return switch (facing) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            default -> BlockFace.NORTH;
        };
    }

    // ---- block data ----

    static BlockData axis(Material type, org.bukkit.Axis axis) {
        BlockData data = type.createBlockData();
        if (data instanceof Orientable orientable) {
            orientable.setAxis(axis);
        }
        return data;
    }

    static BlockData stairs(Material type, BlockFace facing) {
        Stairs data = (Stairs) type.createBlockData();
        data.setFacing(facing);
        data.setHalf(Bisected.Half.BOTTOM);
        return data;
    }

    static BlockData slab(Material type, boolean top) {
        Slab data = (Slab) type.createBlockData();
        data.setType(top ? Slab.Type.TOP : Slab.Type.BOTTOM);
        return data;
    }

    static BlockData facing(Material type, BlockFace facing) {
        BlockData data = type.createBlockData();
        if (data instanceof Directional directional && directional.getFaces().contains(facing)) {
            directional.setFacing(facing);
        }
        return data;
    }
}
