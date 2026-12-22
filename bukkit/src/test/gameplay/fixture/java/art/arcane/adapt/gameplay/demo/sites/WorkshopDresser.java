package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.TrapDoor;

/**
 * A workshop in village A, with four viewpoints. Home is the yard in front of the workshop: the small village house
 * that stood here is replaced by a wider fieldstone house with a lean-to roof falling toward the yard (front wall at
 * z -6, so the north view stays 4 to 8), an open woodshed against its east end and a chimney on the west gable. The
 * stations the sets place at (0, 0, -1) stand in the trodden yard between the door and the street. Square is the
 * village plaza to the north, looking past the huts; lane is the grass verge of the street south, with two village
 * houses behind it; rise is the meadow shelf on the hill east of the village, with oaks and birches on the slope above.
 * Every pad leaves village buildings alone: a column whose ground is not natural soil or stone is never reshaped.
 */
public final class WorkshopDresser implements SiteDresser {
    private static final int REACH = 6;
    private static final double RELIEF = 0.5;
    private static final DemoSite.Rect HOUSE = new DemoSite.Rect(-7, -12, 5, -6);
    private static final DemoSite.Rect OLD_HOUSE = new DemoSite.Rect(-8, -14, 9, -4);
    private static final int FLOOR = 1;
    private static final DemoSite.Rect WEST_TERRACE = new DemoSite.Rect(-19, -13, -3, 6);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        HomeCraft craft = new HomeCraft(shape);
        DemoSite.Viewpoint squareView = site.viewpoint("square");
        DemoSite.Viewpoint laneView = site.viewpoint("lane");
        DemoSite.Viewpoint riseView = site.viewpoint("rise");
        clearOldHouse(shape);
        for (DemoSite.Pad pad : site.pads()) {
            FieldWork.removeTrees(shape, pad.rect().grow(3), pad.y() - 4, pad.y() + pad.clear() + 4);
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), false);
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> natural(shape, x, z) && !HOUSE.contains(x, z));
        }
        HomeCraft.lowerStep(shape, SiteShaping.irregular(WEST_TERRACE, 0, 4, shape.seed() ^ 0x7E5L), -1);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            FieldWork.capSoft(shape, band.rect(), band.y1() - 1, 2);
        }
        DemoSite.Pad squarePad = padAt(site, squareView);
        HomeCraft.lowerStep(shape, SiteShaping.Mask.of(squarePad.rect().grow(1)), squarePad.y() - 1);
        HomeCraft.lowerStep(shape, SiteShaping.irregular(new DemoSite.Rect(-13, -37, 1, -30), 0, 4, shape.seed() ^ 0x29L), squarePad.y() - 1);
        HomeCraft.lowerStep(shape, SiteShaping.irregular(new DemoSite.Rect(-2, -31, 3, -20), 0, 3, shape.seed() ^ 0x20L), squarePad.y() - 1);
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            keep.add(pad.rect().grow(2));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        keep.add(OLD_HOUSE.grow(1));
        HomeCraft.warp(shape, new DemoSite.Rect(-22, -16, 12, 20), keep, 3.0, 6.0, 1, 0x3A7L);
        DemoSite.Rect walls = house(shape, craft);
        int door = (walls.x1() + walls.x2()) / 2;
        nature.trample(new SiteShaping.Point(door, walls.z2() + 1), 2.2);
        nature.path(List.of(new SiteShaping.Point(door, walls.z2() + 1), new SiteShaping.Point(1, -3), new SiteShaping.Point(3, -2)), 0.6, 0.8, 2.0);
        nature.path(List.of(new SiteShaping.Point(3, -2), new SiteShaping.Point(6, 5), new SiteShaping.Point(7, 10)), 0.45, 1.2, 2.0);
        nature.trample(new SiteShaping.Point(-6, -25), 1.6);
        stall(shape, craft, squareView);
        gardenWall(shape, craft, laneView);
        ruin(shape, craft, riseView);
        BuildingKit kit = new BuildingKit(shape);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x1() - 3, walls.z1() + 2, BlockFace.EAST);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), -8, -35, BlockFace.SOUTH);
        DemoSite.Rect square = squarePad.rect();
        List<DemoSite.Rect> squareKeep = new ArrayList<>(List.of(square.grow(-1), new DemoSite.Rect(squareView.at().x() - 5,
                squareView.at().z() - 6, squareView.at().x() + 4, squareView.at().z() - 3)));
        for (DemoSite.CameraBand band : squareView.cameraBands()) {
            squareKeep.add(band.rect().grow(1));
        }
        FieldWork.ragSteps(shape, square.grow(8), squareKeep, 0x5A0EL);
        fillPits(shape, square.grow(10), squareKeep);
        List<DemoSite.Rect> riseKeep = new ArrayList<>(List.of(padAt(site, riseView).rect().grow(1), new DemoSite.Rect(riseView.at().x() - 7,
                riseView.at().z() - 6, riseView.at().x() + 5, riseView.at().z() - 3)));
        for (DemoSite.CameraBand band : riseView.cameraBands()) {
            riseKeep.add(band.rect().grow(1));
        }
        FieldWork.ragSteps(shape, new DemoSite.Rect(28, -12, 62, 24), riseKeep, 0x415EL);
        regrow(shape, nature, site, walls);
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(52, -6, 62, 22), 1, 6, shape.seed() ^ 0x52L), 7, 4.5,
                List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(36, -12, 50, -3), 1, 5, shape.seed() ^ 0x36L), 4, 4.5,
                List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-7, -49, 10, -36), 1, 5, shape.seed() ^ 0x46L), 7, 4.0,
                List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-6, -17, 4, -14), 0, 4, shape.seed() ^ 0x17L), 2, 5.0,
                List.of(Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-20, -6, -12, 4), 1, 4, shape.seed() ^ 0x1CL), 2, 5.0,
                List.of(Nature.Species.OAK, Nature.Species.BIRCH));
        HomeCraft.clearSightLines(shape);
        craft.settleWater();
        craft.settleGround();
        craft.settleLeaves();
        craft.connect();
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    private static DemoSite.Pad padAt(DemoSite site, DemoSite.Viewpoint viewpoint) {
        return site.pads().stream().filter(pad -> pad.rect().contains(viewpoint.at().x(), viewpoint.at().z())).findFirst().orElseThrow();
    }

    private static Material stone(long seed, int x, int y, int z, List<Material> mix) {
        double roll = NaturalPlan.hash(seed, x * 31 + y, z);
        return mix.get(Math.min(mix.size() - 1, (int) (roll * mix.size())));
    }

    /**
     * A market stall behind the square's stations: a cobble footing and spruce plank back wall two columns behind the
     * station, barrels stacked along its east end, fence posts at the open front corners and a slab canopy over the back,
     * a lantern under it. Nothing stands over the pad.
     */
    private static void stall(SiteShaping shape, HomeCraft craft, DemoSite.Viewpoint view) {
        int x0 = view.at().x();
        int y0 = view.at().y();
        int z0 = view.at().z();
        int back = z0 - 4;
        long seed = shape.seed() ^ 0x57A1L;
        for (int x = x0 - 3; x <= x0 + 2; x++) {
            for (int y = soil(shape, x, back, y0) + 1; y < y0; y++) {
                craft.set(x, y, back, Material.COBBLESTONE);
            }
            craft.set(x, y0, back, stone(seed, x, y0, back, List.of(Material.COBBLESTONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE)));
            craft.set(x, y0 + 1, back, Material.SPRUCE_PLANKS);
            craft.set(x, y0 + 2, back, x == x0 - 1 || x == x0 ? Material.AIR : Material.SPRUCE_PLANKS);
        }
        craft.set(x0 + 1, y0, back, Material.BARREL);
        craft.set(x0 + 2, y0, back, Material.BARREL);
        craft.set(x0 + 2, y0 + 1, back, Material.BARREL);
        for (int x : new int[] {x0 - 3, x0 + 2}) {
            for (int y = soil(shape, x, back + 1, y0) + 1; y <= y0 + 2; y++) {
                craft.set(x, y, back + 1, Material.SPRUCE_FENCE);
            }
        }
        for (int x = x0 - 4; x <= x0 + 3; x++) {
            craft.set(x, y0 + 3, back - 1, HomeCraft.slab(Material.SPRUCE_SLAB, false));
            craft.set(x, y0 + 3, back, Material.SPRUCE_PLANKS);
            craft.set(x, y0 + 3, back + 1, HomeCraft.slab(Material.SPRUCE_SLAB, false));
        }
        craft.set(x0 - 2, y0 + 2, back + 1, HomeCraft.lantern(true));
    }

    /**
     * A dry-stone field wall along the west side of the lane's verge: a continuous course with a second course in runs
     * that break where the noise drops, so the top steps down in places instead of alternating block by block. Hay bales
     * and a composter lean on its outside.
     */
    private static void gardenWall(SiteShaping shape, HomeCraft craft, DemoSite.Viewpoint view) {
        int x0 = view.at().x();
        int y0 = view.at().y();
        int z0 = view.at().z();
        int wallX = x0 - 4;
        long seed = shape.seed() ^ 0x6A11L;
        List<Material> mix = List.of(Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.STONE, Material.ANDESITE, Material.COBBLESTONE);
        for (int z = z0 - 3; z <= z0 + 5; z++) {
            boolean end = z == z0 - 3 || z == z0 + 5;
            int height = !end && SiteShaping.noise(seed, z / 3.0, 0.5) > 0.38 ? 2 : 1;
            for (int y = soil(shape, wallX, z, y0) + 1; y < y0 + height; y++) {
                craft.set(wallX, y, z, stone(seed, wallX, y, z, mix));
            }
        }
        int outside = wallX - 1;
        craft.set(outside, soil(shape, outside, z0 - 1, y0) + 1, z0 - 1, HomeCraft.log(Material.HAY_BLOCK, org.bukkit.Axis.Z));
        craft.set(outside, soil(shape, outside, z0, y0) + 1, z0, HomeCraft.log(Material.HAY_BLOCK, org.bukkit.Axis.X));
        craft.set(outside, soil(shape, outside, z0 - 1, y0) + 2, z0 - 1, HomeCraft.log(Material.HAY_BLOCK, org.bukkit.Axis.X));
        craft.set(outside, soil(shape, outside, z0 + 3, y0) + 1, z0 + 3, Material.COMPOSTER);
    }

    /**
     * The broken end of an old chapel on the rise, behind its stations: a back wall that stands four blocks at its west
     * corner and crumbles east, an arched window gap, a west wall falling away toward the yard, and rubble at the feet.
     * The library's shelves stand inside its corner.
     */
    private static void ruin(SiteShaping shape, HomeCraft craft, DemoSite.Viewpoint view) {
        int x0 = view.at().x();
        int y0 = view.at().y();
        int z0 = view.at().z();
        int back = z0 - 4;
        int west = x0 - 5;
        long seed = shape.seed() ^ 0x2C1EL;
        List<Material> mix = List.of(Material.STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.CRACKED_STONE_BRICKS,
                Material.STONE_BRICKS, Material.MOSSY_COBBLESTONE, Material.COBBLESTONE);
        int[] backHeights = {4, 4, 4, 3, 4, 3, 2, 2, 1};
        for (int i = 0; i < backHeights.length; i++) {
            int x = west + i;
            for (int y = soil(shape, x, back, y0) + 1; y < y0 + backHeights[i]; y++) {
                boolean window = (x == x0 - 2 || x == x0 - 1) && (y == y0 + 1 || y == y0 + 2);
                craft.set(x, y, back, window ? Material.AIR.createBlockData() : stone(seed, x, y, back, mix).createBlockData());
            }
            if (backHeights[i] >= 2 && NaturalPlan.hash(seed ^ 0x51L, x, back) < 0.45) {
                craft.set(x, y0 + backHeights[i], back, HomeCraft.slab(Material.STONE_BRICK_SLAB, false));
            }
        }
        craft.set(x0 - 2, y0 + 3, back, HomeCraft.stairs(Material.STONE_BRICK_STAIRS, BlockFace.WEST, true));
        craft.set(x0 - 1, y0 + 3, back, HomeCraft.stairs(Material.STONE_BRICK_STAIRS, BlockFace.EAST, true));
        int[] westHeights = {4, 3, 3, 2, 1};
        for (int i = 0; i < westHeights.length; i++) {
            int z = back + 1 + i;
            for (int y = soil(shape, west, z, y0) + 1; y < y0 + westHeights[i]; y++) {
                craft.set(west, y, z, stone(seed, west, y, z, mix));
            }
        }
        int[][] rubble = {{west - 1, back + 2}, {west - 1, back - 1}, {x0 + 4, back}, {x0 + 5, back - 1}, {west + 2, back - 1}, {x0 + 1, back - 2}};
        for (int[] spot : rubble) {
            int ground = soil(shape, spot[0], spot[1], y0);
            boolean slab = NaturalPlan.hash(seed ^ 0x77L, spot[0], spot[1]) < 0.5;
            craft.set(spot[0], ground + 1, spot[1], slab ? HomeCraft.slab(Material.COBBLESTONE_SLAB, false)
                    : Material.MOSSY_COBBLESTONE.createBlockData());
        }
    }

    /**
     * Raises every soil or path column of the rect that sits below three of its four neighbours, or below both
     * neighbours on one axis, so the pad cut leaves no one-block pits or trenches in the village track. The column keeps its top block (grass or path).
     */
    private static void fillPits(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keep) {
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                boolean kept = false;
                for (DemoSite.Rect area : keep) {
                    kept |= area.contains(x, z);
                }
                int ground = shape.ground(x, z);
                Material top = shape.block(x, ground, z).getType();
                Material above = shape.block(x, ground + 1, z).getType();
                if (kept || top != Material.GRASS_BLOCK && top != Material.DIRT && top != Material.DIRT_PATH && top != Material.COARSE_DIRT
                        || !above.isAir() && !SiteShaping.lowPlant(above)) {
                    continue;
                }
                int higher = 0;
                for (int[] side : sides) {
                    higher += shape.ground(x + side[0], z + side[1]) > ground ? 1 : 0;
                }
                boolean acrossX = shape.ground(x + 1, z) > ground && shape.ground(x - 1, z) > ground;
                boolean acrossZ = shape.ground(x, z + 1) > ground && shape.ground(x, z - 1) > ground;
                if (higher >= 3 || acrossX || acrossZ) {
                    shape.set(x, ground, z, Material.DIRT);
                    shape.set(x, ground + 1, z, top == Material.DIRT ? Material.GRASS_BLOCK : top);
                    if (SiteShaping.lowPlant(above)) {
                        shape.set(x, ground + 2, z, Material.AIR);
                    }
                }
            }
        }
    }

    /** Clears the village house that stood on the lot: built blocks above ground go, its floor turns back to soil. */
    private static void clearOldHouse(SiteShaping shape) {
        BlockData air = Material.AIR.createBlockData();
        for (int x = OLD_HOUSE.x1(); x <= OLD_HOUSE.x2(); x++) {
            for (int z = OLD_HOUSE.z1(); z <= OLD_HOUSE.z2(); z++) {
                for (int y = -2; y <= 10; y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (!built(type)) {
                        continue;
                    }
                    shape.set(x, y, z, y >= 0 ? air : y == -1 ? Material.GRASS_BLOCK.createBlockData() : Material.DIRT.createBlockData());
                }
            }
        }
    }

    private static boolean built(Material type) {
        String name = type.name();
        return name.contains("PLANKS") || name.contains("COBBLESTONE") || name.contains("STAIRS") || name.contains("GLASS")
                || name.contains("DOOR") || name.endsWith("_BED") || name.contains("SLAB") || name.contains("TORCH") || name.contains("FENCE")
                || type == Material.CRAFTING_TABLE || type == Material.CHEST || type == Material.BARREL || Tag.LOGS.isTagged(type);
    }

    /** True when the column's top block is soil, sand, gravel or stone: a village building or lamp is never reshaped. */
    private static boolean natural(SiteShaping shape, int x, int z) {
        Material top = shape.block(x, shape.ground(x, z), z).getType();
        return Tag.DIRT.isTagged(top) || Tag.BASE_STONE_OVERWORLD.isTagged(top) || Tag.SAND.isTagged(top) || top == Material.GRAVEL
                || top == Material.DIRT_PATH || top == Material.CLAY || top == Material.FARMLAND;
    }

    /**
     * The workshop from the building kit with the lot's wood and roof: fieldstone walls, door in the middle of the front,
     * the lean-to roof low over the yard. The front corners are cobblestone quoins instead of logs (S8 keeps logs out
     * of the work zone), two shuttered windows sit off the door's axis, a chimney rises on the west gable and an open
     * woodshed leans on the east end. Returns the outer wall rect.
     */
    private static DemoSite.Rect house(SiteShaping shape, HomeCraft craft) {
        NaturalPlan.Building lot = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 0), HOUSE, shape.seed());
        NaturalPlan.Building plan = new NaturalPlan.Building(HOUSE, lot.wood(), lot.roof(), lot.wallHeight(), lot.wear());
        BuildingKit.Wood wood = BuildingKit.Wood.of(plan.wood());
        int top = FLOOR + plan.wallHeight() - 1;
        DemoSite.Rect walls = new BuildingKit(shape).build(plan, FLOOR, BlockFace.SOUTH, BuildingKit.Style.FIELDSTONE);
        int step = walls.z2() + 1;
        for (int x = walls.x1() - 1; x <= walls.x2() + 1; x++) {
            for (int y = FLOOR; y <= FLOOR + 1; y++) {
                if (SiteShaping.groundBlock(shape.block(x, y, step))) {
                    shape.set(x, y, step, Material.AIR);
                }
            }
            boolean shoulder = x <= walls.x1() || x >= walls.x2();
            if (!shoulder) {
                shape.set(x, FLOOR - 1, step, Material.AIR);
                shape.set(x, FLOOR - 1, walls.z2(), (x * 7 + 3) % 4 == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
            }
            int grass = shoulder ? FLOOR - 1 : FLOOR - 2;
            if (!SiteShaping.groundBlock(shape.block(x, grass - 1, step))) {
                shape.set(x, grass - 1, step, Material.DIRT);
            }
            shape.set(x, grass, step, Material.GRASS_BLOCK);
        }
        shape.set((walls.x1() + walls.x2()) / 2, FLOOR - 1, step, HomeCraft.stairs(Material.COBBLESTONE_STAIRS, BlockFace.NORTH, false));
        for (int y = FLOOR; y <= top; y++) {
            for (int x : new int[] {walls.x1(), walls.x2()}) {
                shape.set(x, y, walls.z2(), (x + y) % 3 == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
            }
        }
        for (int x : new int[] {walls.x1() + 2, walls.x2() - 3}) {
            window(shape, wood, x, FLOOR + 1, walls.z2());
        }
        int chimneyZ = walls.z1() + 2;
        for (int y = soil(shape, walls.x1() - 1, chimneyZ) + 1; y <= top + 5; y++) {
            shape.set(walls.x1() - 1, y, chimneyZ, y == top + 5 ? Material.COBBLESTONE_WALL : y % 3 == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
        }
        woodshed(shape, craft, walls, top);
        shape.set(walls.x1() + 1, FLOOR, walls.z1() + 1, Material.CRAFTING_TABLE);
        shape.set(walls.x1() + 2, FLOOR, walls.z1() + 1, Material.BARREL);
        shape.set(walls.x2() - 1, FLOOR, walls.z1() + 1, HomeCraft.facing(Material.CHEST, BlockFace.SOUTH));
        shape.set(walls.x2() - 1, FLOOR, walls.z1() + 3, HomeCraft.facing(Material.FURNACE, BlockFace.WEST));
        shape.set(walls.x1() + 2, FLOOR + 1, walls.z1() + 1, HomeCraft.lantern(false));
        return walls;
    }

    /** The top ground block of a column at or below the floor, skipping the roof and eaves built over it. */
    private static int soil(SiteShaping shape, int x, int z) {
        return soil(shape, x, z, FLOOR);
    }

    /** The top ground block of a column at or below {@code floor}. */
    private static int soil(SiteShaping shape, int x, int z, int floor) {
        int y = floor;
        while (y > floor - 10 && !SiteShaping.groundBlock(shape.block(x, y, z))) {
            y--;
        }
        return y;
    }

    private static void window(SiteShaping shape, BuildingKit.Wood wood, int x, int y, int z) {
        shape.set(x, y, z, Material.GLASS_PANE.createBlockData("[east=true,west=true]"));
        TrapDoor shutter = (TrapDoor) wood.trapdoor().createBlockData();
        shutter.setFacing(BlockFace.SOUTH);
        shutter.setOpen(true);
        shutter.setHalf(Bisected.Half.TOP);
        shape.set(x - 1, y, z + 1, shutter);
    }

    /** An open woodshed on the east end: two fence posts, a slab roof at eave height, logs stacked at the back, a smithing table. */
    private static void woodshed(SiteShaping shape, HomeCraft craft, DemoSite.Rect walls, int top) {
        int x1 = walls.x2() + 1;
        int x2 = walls.x2() + 3;
        int z1 = walls.z1() + 1;
        int z2 = walls.z2() - 1;
        for (int z : new int[] {z1, z2}) {
            for (int y = soil(shape, x2, z) + 1; y < top; y++) {
                craft.set(x2, y, z, Material.SPRUCE_FENCE.createBlockData());
            }
        }
        for (int x = x1; x <= x2; x++) {
            for (int z = z1 - 1; z <= z2 + 1; z++) {
                craft.set(x, top, z, HomeCraft.slab(Material.SPRUCE_SLAB, false));
            }
        }
        BlockData logs = HomeCraft.log(Material.OAK_LOG, Axis.Z);
        for (int z = z1; z <= z1 + 2; z++) {
            int base = soil(shape, x1, z) + 1;
            craft.set(x1, base, z, logs);
            craft.set(x1 + 1, base, z, logs);
            if (z < z1 + 2) {
                craft.set(x1, base + 1, z, logs);
            }
        }
        craft.set(x1 + 1, soil(shape, x1 + 1, z2) + 1, z2, Material.SMITHING_TABLE);
    }

    /** Grass and flowers by biome over every outline, sparse low tufts on the cores, tall grass along the house foot. */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, DemoSite.Rect walls) {
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.AZURE_BLUET), List.of(26, 1, 1));
        Nature.Flora verge = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.BUSH), List.of(20, 10, 3, 3));
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH, shape.seed());
            for (DemoSite.Pad other : site.pads()) {
                apron.minus(other.rect());
            }
            for (DemoSite.CameraBand band : site.cameraBands()) {
                apron.minus(band.rect());
            }
            apron.minus(walls.grow(3));
            nature.flora(apron, 0.32, 5.0, null);
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.14, 4.0, tufts);
        }
        SiteShaping.Mask foot = SiteShaping.Mask.of(new DemoSite.Rect(walls.x1() - 3, walls.z1() - 3, walls.x1() - 1, walls.z2()));
        nature.flora(foot, 0.5, 3.0, verge);
        SiteShaping.Mask back = SiteShaping.Mask.of(new DemoSite.Rect(walls.x1() - 2, walls.z1() - 4, walls.x2() + 4, walls.z1() - 1));
        nature.flora(back, 0.45, 3.0, verge);
        for (int x = walls.x1(); x <= walls.x2(); x++) {
            Block below = shape.block(x, FLOOR - 1, walls.z2() + 1);
            if (below.getType() == Material.GRASS_BLOCK && NaturalPlan.hash(shape.seed() ^ 0xF007L, x, walls.z2()) < 0.3) {
                shape.set(x, FLOOR, walls.z2() + 1, Material.SHORT_GRASS);
            }
        }
    }
}
