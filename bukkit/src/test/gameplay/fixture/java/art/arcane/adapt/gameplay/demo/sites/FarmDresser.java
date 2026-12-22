package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;

/**
 * A smallholding at the edge of village D, with three viewpoints. Home is the yard below the low plateau that carries
 * the cottage; the plateau bank is bent out of its ruled line, and the cottage path climbs it by a worn notch and a
 * stone step. Field stands on the headland at the south edge of the wheat field that fills the lower terrace north-east
 * of the yard: the field is tilled on one level, watered from dug holes, in patches of wheat at mixed ripeness with
 * carrots and potatoes, and closed to the north by a hedgerow of oaks carrying bee nests. Grove is the damp hollow
 * east of the yard under the trees of the rising ground, where a mushroom patch would take. Ground is worn only where
 * feet go: the cottage door down to the yard, the yard to the field, and along the headland.
 */
public final class FarmDresser implements SiteDresser {
    private static final int REACH = 6;
    private static final double RELIEF = 0.45;
    private static final int FIELD_TOP = -2;
    private static final DemoSite.Rect COTTAGE_LOT = new DemoSite.Rect(-18, -3, -10, 5);
    private static final DemoSite.Rect GARDEN = new DemoSite.Rect(-15, 8, -7, 15);
    private static final DemoSite.Rect FIELD = new DemoSite.Rect(-4, -30, 31, -14);
    private static final DemoSite.Rect HEDGE = new DemoSite.Rect(-8, -38, 33, -32);
    private static final DemoSite.Rect PUDDLE = new DemoSite.Rect(11, 6, 17, 11);
    private static final DemoSite.Rect WEST_SLOPE = new DemoSite.Rect(-30, -22, -20, -6);
    private static final DemoSite.Rect GROVE_EAST = new DemoSite.Rect(30, -4, 40, 16);
    private static final DemoSite.Rect GROVE_NORTH = new DemoSite.Rect(17, -9, 30, -2);
    private static final DemoSite.Rect SHAPED = new DemoSite.Rect(-26, -40, 44, 24);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        HomeCraft craft = new HomeCraft(shape);
        SiteShaping.Mask field = SiteShaping.irregular(FIELD, 3, 7, shape.seed() ^ 0xF1E1DL);
        List<DemoSite.Rect> zones = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            zones.add(pad.rect().grow(3));
            FieldWork.removeTrees(shape, pad.rect().grow(REACH + 2), pad.y() - 4, pad.y() + pad.clear() + 4);
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), false);
        }
        FieldWork.removeTrees(shape, FIELD.grow(1), FIELD_TOP - 3, FIELD_TOP + 12);
        level(shape, field, FIELD_TOP);
        List<DemoSite.Rect> bankKeep = new ArrayList<>(List.of(COTTAGE_LOT.grow(2), GARDEN.grow(1)));
        for (DemoSite.Pad pad : site.pads()) {
            bankKeep.add(pad.rect().grow(1));
        }
        bank(shape, field, FIELD_TOP, bankKeep);
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF,
                    (x, z) -> !COTTAGE_LOT.grow(1).contains(x, z) && !field.contains(x, z));
        }
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            keep.add(pad.rect().grow(1));
        }
        keep.addAll(List.of(COTTAGE_LOT.grow(2), GARDEN.grow(1), FIELD.grow(1)));
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        HomeCraft.warp(shape, SHAPED, keep, 3.5, 7.0, 1, 0xBA4CL);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            FieldWork.capSoft(shape, band.rect(), band.y1() - 1, 2);
        }
        DemoSite.Rect walls = cottage(shape, nature, craft);
        int door = (walls.z1() + walls.z2()) / 2;
        climb(shape, craft, walls.x2() + 1, door);
        SiteShaping.Mask sown = SiteShaping.irregular(FIELD, 3, 7, shape.seed() ^ 0xF1E1DL);
        for (DemoSite.Rect zone : zones) {
            sown.minus(zone);
        }
        tilled(shape, sown, 7, List.of(Material.WHEAT, Material.WHEAT, Material.WHEAT, Material.CARROTS, Material.WHEAT, Material.POTATOES, Material.WHEAT));
        garden(shape, craft);
        puddle(shape);
        DemoSite.Viewpoint fieldView = site.viewpoint("field");
        int fx = fieldView.at().x();
        int fz = fieldView.at().z();
        nature.path(List.of(new SiteShaping.Point(walls.x2() + 1, door), new SiteShaping.Point(-5, door + 1), new SiteShaping.Point(-1, 4),
                new SiteShaping.Point(4, 5), new SiteShaping.Point(12, 7)), 0.5, 1.6, 3.0);
        nature.path(List.of(new SiteShaping.Point(1, 3), new SiteShaping.Point(4, -4), new SiteShaping.Point(fx - 2, fz + 3),
                new SiteShaping.Point(fx, fz - 1)), 0.45, 1.3, 2.5);
        nature.path(List.of(new SiteShaping.Point(-3, -15), new SiteShaping.Point(fx - 6, fz - 3), new SiteShaping.Point(fx + 5, fz - 3),
                new SiteShaping.Point(29, -15)), 0.45, 1.1, 4.0);
        nature.trample(new SiteShaping.Point(walls.x2() + 1, door), 2.0);
        nature.trample(new SiteShaping.Point(fx, fz - 2), 1.7);
        regrow(shape, nature, site, walls);
        trees(shape, nature, zones);
        BuildingKit kit = new BuildingKit(shape);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x1() + 1, walls.z1() - 5, BlockFace.EAST);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), -7, -17, BlockFace.SOUTH);
        HomeCraft.clearSightLines(shape);
        craft.settleWater();
        craft.settleGround();
        craft.settleLeaves();
        craft.connect();
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    /** Brings every soil column of the mask to {@code top}: cut down or filled with dirt, a grass top, plants cleared. */
    private static void level(SiteShaping shape, SiteShaping.Mask mask, int top) {
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData grass = Material.GRASS_BLOCK.createBlockData();
        BlockData air = Material.AIR.createBlockData();
        for (SiteShaping.Point point : mask.points()) {
            int ground = shape.ground(point.x(), point.z());
            Material surface = shape.block(point.x(), ground, point.z()).getType();
            if (surface != Material.GRASS_BLOCK && surface != Material.DIRT && surface != Material.COARSE_DIRT && surface != Material.DIRT_PATH) {
                continue;
            }
            HomeCraft.clearPlant(shape, point.x(), ground + 1, point.z());
            for (int y = ground; y > top; y--) {
                shape.set(point.x(), y, point.z(), air);
            }
            for (int y = ground; y < top; y++) {
                shape.set(point.x(), y, point.z(), dirt);
            }
            shape.set(point.x(), top, point.z(), grass);
        }
    }

    /**
     * Lays the ground round the levelled field back in a slope: within four columns of the field no column stands more
     * than a block above the field for every 1.25 columns out (with noise), so the cut leaves a sloping bank instead of a
     * straight two-block dirt face.
     */
    private static void bank(SiteShaping shape, SiteShaping.Mask field, int top, List<DemoSite.Rect> keepOut) {
        DemoSite.Rect reach = field.bounds().grow(4);
        SiteShaping.Mask ring = new SiteShaping.Mask(reach);
        for (int x = reach.x1(); x <= reach.x2(); x++) {
            for (int z = reach.z1(); z <= reach.z2(); z++) {
                if (!field.contains(x, z) && !HomeCraft.inside(keepOut, x, z)) {
                    ring.put(x, z, true);
                }
            }
        }
        long seed = shape.seed() ^ 0xBA2CL;
        FieldWork.capGround(shape, ring, (x, z) -> {
            double nearest = 9.0;
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (field.contains(x + dx, z + dz)) {
                        nearest = Math.min(nearest, Math.sqrt(dx * dx + dz * dz));
                    }
                }
            }
            return top + (int) Math.floor(nearest * 0.8 + SiteShaping.noise(seed, x / 4.0, z / 4.0) * 0.9);
        });
    }

    /**
     * The cottage path where it climbs the plateau bank: the bank is taken down a block in a worn notch around the path
     * (so the riser steps back toward the door instead of running straight past it) and a mossy stone step sits in the
     * riser where the path meets it.
     */
    private static void climb(SiteShaping shape, HomeCraft craft, int doorX, int doorZ) {
        SiteShaping.Mask notch = SiteShaping.irregular(new DemoSite.Rect(doorX + 2, doorZ - 1, -3, doorZ + 3), 0, 3, shape.seed() ^ 0xC1AL);
        HomeCraft.lowerStep(shape, notch, -1);
        for (int x = doorX + 1; x <= -2; x++) {
            int z = doorZ + 1;
            if (shape.ground(x, z) == -1 && shape.ground(x - 1, z) == 0 && shape.block(x, 0, z).getType().isAir()) {
                craft.set(x, 0, z, HomeCraft.stairs(Material.MOSSY_COBBLESTONE_STAIRS, BlockFace.WEST, false));
                break;
            }
        }
    }

    /**
     * The cottage from the building kit on the plateau's west edge, its floor one above the plateau top, door to the
     * east. A woodshed lean-to on the north gable and a fieldstone chimney through the south eave make the two ends
     * differ; inside are a bed, a table, a furnace and a barrel. Returns the outer wall rect.
     */
    private static DemoSite.Rect cottage(SiteShaping shape, Nature nature, HomeCraft craft) {
        NaturalPlan.Building plan = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 0), COTTAGE_LOT, shape.seed());
        int floor = 1;
        FieldWork.removeTrees(shape, plan.footprint().grow(4), floor - 4, floor + 12);
        shape.clearVegetation(plan.footprint().grow(2), floor - 3, floor + 10, false);
        BuildingKit kit = new BuildingKit(shape);
        DemoSite.Rect walls = kit.build(plan, floor, BlockFace.EAST, BuildingKit.Style.FIELDSTONE);
        BuildingKit.Wood wood = BuildingKit.Wood.of(plan.wood());
        int top = floor + plan.wallHeight() - 1;
        for (int x : new int[] {walls.x1() + 1, walls.x2() - 1}) {
            int ground = shape.ground(x, walls.z1() - 3);
            for (int y = ground + 1; y <= floor; y++) {
                craft.set(x, y, walls.z1() - 3, wood.fence().createBlockData());
            }
        }
        for (int x = walls.x1(); x <= walls.x2(); x++) {
            for (int z = walls.z1() - 3; z <= walls.z1() - 1; z++) {
                craft.set(x, floor + 1, z, HomeCraft.slab(wood.slab(), true));
            }
        }
        BlockData logs = HomeCraft.log(Material.OAK_LOG, Axis.X);
        for (int x = walls.x1() + 1; x <= walls.x2() - 1; x++) {
            int ground = soil(shape, x, walls.z1() - 1, floor);
            craft.set(x, ground + 1, walls.z1() - 1, logs);
            if (x < walls.x2() - 2 && ground + 2 <= floor) {
                craft.set(x, ground + 2, walls.z1() - 1, logs);
            }
        }
        int ridge = top + (walls.width() + 2) / 2 + 2;
        int chimneyX = walls.x1() + 1;
        for (int y = soil(shape, chimneyX, walls.z2() + 1, floor) + 1; y <= ridge; y++) {
            craft.set(chimneyX, y, walls.z2() + 1, y == ridge ? Material.COBBLESTONE_WALL : y % 3 == 0 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
        }
        int midX = (walls.x1() + walls.x2()) / 2;
        int window = (walls.z1() + walls.z2()) / 2 - 2;
        shape.set(walls.x2(), floor + 1, window, Material.GLASS_PANE.createBlockData("[north=true,south=true]"));
        shape.set(walls.x2() + 1, floor + 1, window - 1, wood.trapdoor().createBlockData("[facing=east,open=true,half=top]"));
        Bed foot = (Bed) Material.RED_BED.createBlockData();
        foot.setFacing(BlockFace.SOUTH);
        foot.setPart(Bed.Part.FOOT);
        Bed head = (Bed) Material.RED_BED.createBlockData();
        head.setFacing(BlockFace.SOUTH);
        head.setPart(Bed.Part.HEAD);
        shape.set(walls.x1() + 1, floor, walls.z2() - 2, foot);
        shape.set(walls.x1() + 1, floor, walls.z2() - 1, head);
        shape.set(walls.x1() + 1, floor, walls.z1() + 1, Material.CRAFTING_TABLE);
        shape.set(midX, floor, walls.z1() + 1, HomeCraft.facing(Material.FURNACE, BlockFace.SOUTH));
        shape.set(walls.x2() - 1, floor, walls.z2() - 1, Material.BARREL);
        shape.set(walls.x2() - 1, floor + 1, walls.z2() - 1, HomeCraft.lantern(false));
        nature.hangingLantern(walls.x2() + 1, top - 1, (walls.z1() + walls.z2()) / 2 + 1);
        return walls;
    }

    /**
     * Rain water standing in the shallow dip south-east of the yard: one block deep where the ground sits lowest, clay
     * and dirt under it, a lily pad or two, and two clumps of reeds where the bank is wettest.
     */
    private static void puddle(SiteShaping shape) {
        int lowest = Integer.MAX_VALUE;
        for (int x = PUDDLE.x1(); x <= PUDDLE.x2(); x++) {
            for (int z = PUDDLE.z1(); z <= PUDDLE.z2(); z++) {
                lowest = Math.min(lowest, shape.ground(x, z));
            }
        }
        BlockData water = Material.WATER.createBlockData();
        Random random = new Random(shape.seed() ^ 0x90DDL);
        List<SiteShaping.Point> wet = new ArrayList<>();
        for (SiteShaping.Point point : SiteShaping.irregular(PUDDLE, 2, 3, shape.seed() ^ 0x9DL).points()) {
            int ground = shape.ground(point.x(), point.z());
            if (ground != lowest) {
                continue;
            }
            boolean held = true;
            for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                held &= shape.ground(point.x() + side[0], point.z() + side[1]) >= lowest;
            }
            if (held) {
                wet.add(point);
            }
        }
        for (SiteShaping.Point point : wet) {
            clearAbove(shape, point.x(), lowest + 1, point.z());
            shape.set(point.x(), lowest - 1, point.z(), random.nextDouble() < 0.5 ? Material.DIRT : Material.CLAY);
            shape.set(point.x(), lowest, point.z(), water);
            if (random.nextDouble() < 0.1) {
                shape.set(point.x(), lowest + 1, point.z(), Material.LILY_PAD);
            }
        }
        int clumps = 0;
        for (SiteShaping.Point point : wet) {
            if (clumps >= 2 || random.nextDouble() > 0.25) {
                continue;
            }
            int bx = point.x() + (random.nextBoolean() ? 1 : -1);
            int bz = point.z();
            if (shape.ground(bx, bz) != lowest + 1 && shape.ground(bx, bz) != lowest) {
                continue;
            }
            boolean placed = false;
            for (int dx = 0; dx <= 1; dx++) {
                int x = bx + dx;
                int ground = shape.ground(x, bz);
                Block top = shape.block(x, ground, bz);
                if (top.getType() != Material.GRASS_BLOCK || !shape.block(x, ground + 1, bz).getType().isAir()) {
                    continue;
                }
                int height = 1 + random.nextInt(3);
                for (int dy = 1; dy <= height; dy++) {
                    shape.set(x, ground + dy, bz, Material.SUGAR_CANE);
                }
                placed = true;
            }
            clumps += placed ? 1 : 0;
        }
    }

    /**
     * Tilled land over the mask on one level: water holes on a jittered grid, each only where all four sides hold it in,
     * then farmland with crops on every column a hole waters, crops picked in patches and ripening unevenly (wheat from
     * green to gold). Columns no hole reaches stay grass, so the edge of the tilled land frays.
     */
    private static void tilled(SiteShaping shape, SiteShaping.Mask area, int spacing, List<Material> crops) {
        DemoSite.Rect bounds = area.bounds();
        Random random = new Random(shape.seed() ^ bounds.hashCode());
        List<int[]> wells = new ArrayList<>();
        for (int gx = bounds.x1() + 2; gx <= bounds.x2(); gx += spacing) {
            for (int gz = bounds.z1() + 2; gz <= bounds.z2(); gz += spacing) {
                int x = gx + random.nextInt(3) - 1;
                int z = gz + random.nextInt(3) - 1;
                if (!area.contains(x, z)) {
                    continue;
                }
                int ground = shape.ground(x, z);
                boolean held = true;
                for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    held &= shape.ground(x + side[0], z + side[1]) >= ground && area.contains(x + side[0], z + side[1]);
                }
                if (held) {
                    wells.add(new int[] {x, ground, z});
                }
            }
        }
        for (int[] well : wells) {
            clearAbove(shape, well[0], well[1] + 1, well[2]);
            shape.set(well[0], well[1], well[2], Material.WATER);
        }
        for (SiteShaping.Point point : area.points()) {
            int ground = shape.ground(point.x(), point.z());
            Material top = shape.block(point.x(), ground, point.z()).getType();
            if (top != Material.GRASS_BLOCK && top != Material.DIRT && top != Material.COARSE_DIRT) {
                continue;
            }
            boolean watered = false;
            for (int[] well : wells) {
                watered |= Math.max(Math.abs(well[0] - point.x()), Math.abs(well[2] - point.z())) <= 4 && well[1] >= ground && well[1] <= ground + 1;
            }
            if (!watered) {
                continue;
            }
            clearAbove(shape, point.x(), ground + 1, point.z());
            shape.set(point.x(), ground, point.z(), HomeCraft.wetFarmland());
            double patch = SiteShaping.noise(shape.seed() ^ 0xC809L ^ bounds.hashCode(), point.x() / 4.0 + 0.3, point.z() / 3.0 + 0.7);
            Material crop = crops.get(Math.min(crops.size() - 1, (int) (patch * crops.size())));
            double ripe = SiteShaping.noise(shape.seed() ^ 0x41BEL, point.x() / 5.0 + 0.2, point.z() / 4.0 + 0.6);
            int age = ripe < 0.3 ? 4 : ripe < 0.55 ? 5 : ripe < 0.75 ? 6 : 7;
            if (NaturalPlan.hash(shape.seed() ^ 0x6A9L, point.x(), point.z()) < 0.04) {
                continue;
            }
            shape.set(point.x(), ground + 1, point.z(), HomeCraft.crop(crop, age));
        }
    }

    /** A kitchen garden on the plateau south of the cottage: a fence on the windward sides with a gate, a composter by it. */
    private static void garden(SiteShaping shape, HomeCraft craft) {
        SiteShaping.Mask plot = SiteShaping.irregular(GARDEN, 1, 4, shape.seed() ^ 0x6A4DL);
        tilled(shape, plot, 9, List.of(Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.CARROTS));
        for (int x = GARDEN.x1() - 1; x <= GARDEN.x2() + 1; x++) {
            fencePost(shape, craft, x, GARDEN.z2() + 1);
        }
        for (int z = GARDEN.z1() - 1; z <= GARDEN.z2(); z++) {
            fencePost(shape, craft, GARDEN.x1() - 1, z);
        }
        int gateZ = GARDEN.z1() + 2;
        int ground = shape.ground(GARDEN.x1() - 1, gateZ);
        craft.set(GARDEN.x1() - 1, ground + 1, gateZ, Material.SPRUCE_FENCE_GATE.createBlockData("[facing=east]"));
        int compostGround = shape.ground(GARDEN.x2() + 1, GARDEN.z1());
        clearAbove(shape, GARDEN.x2() + 1, compostGround + 1, GARDEN.z1());
        shape.set(GARDEN.x2() + 1, compostGround + 1, GARDEN.z1(), Material.COMPOSTER.createBlockData("[level=6]"));
    }

    private static void fencePost(SiteShaping shape, HomeCraft craft, int x, int z) {
        int ground = shape.ground(x, z);
        clearAbove(shape, x, ground + 1, z);
        craft.set(x, ground + 1, z, Material.SPRUCE_FENCE.createBlockData());
    }

    /**
     * Plains grass and flowers in drifts over every outline, sparse low cover on the flat cores, long grass and ferns on
     * the slope west of the cottage and along the plateau bank, a rank strip where the field meets the turf, and ferns and
     * mushrooms in the grove's shade.
     */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, DemoSite.Rect walls) {
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.POPPY, Material.AZURE_BLUET),
                List.of(24, 1, 1, 1));
        Nature.Flora bank = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.FIREFLY_BUSH,
                Material.BUSH), List.of(20, 14, 4, 3, 3));
        Nature.Flora shade = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.FERN, Material.BROWN_MUSHROOM, Material.RED_MUSHROOM,
                Material.TALL_GRASS), List.of(14, 8, 2, 1, 4));
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH, shape.seed());
            for (DemoSite.Pad other : site.pads()) {
                apron.minus(other.rect());
            }
            for (DemoSite.CameraBand band : site.cameraBands()) {
                apron.minus(band.rect());
            }
            apron.minus(walls.grow(1));
            nature.flora(apron, 0.34, 5.0, pad.y() < 0 && pad.rect().x1() > 18 ? shade : null);
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.18, 4.0, tufts);
        }
        SiteShaping.Mask slope = SiteShaping.irregular(new DemoSite.Rect(-24, -18, -15, 16), 2, 6, shape.seed() ^ 0x510EL);
        slope.minus(walls.grow(2));
        slope.minus(GARDEN.grow(1));
        nature.flora(slope, 0.45, 4.0, bank);
        SiteShaping.Mask edge = SiteShaping.irregular(new DemoSite.Rect(-7, -13, -2, 10), 0, 4, shape.seed() ^ 0xED6EL);
        edge.minus(walls.grow(2));
        for (DemoSite.Pad pad : site.pads()) {
            edge.minus(pad.rect());
        }
        nature.flora(edge, 0.5, 2.0, bank);
        SiteShaping.Mask margin = SiteShaping.Mask.of(new DemoSite.Rect(FIELD.x1() - 3, FIELD.z1() - 3, FIELD.x2() + 3, FIELD.z1() + 1));
        nature.flora(margin, 0.55, 3.0, bank);
        nature.flora(SiteShaping.Mask.of(GROVE_EAST), 0.4, 4.0, shade);
        nature.flora(SiteShaping.Mask.of(new DemoSite.Rect(-6, 5, 14, 16)), 0.3, 5.0, null);
    }

    /**
     * Oaks and a birch on the slope down to the lake; the hedgerow north of the field, mostly oak with a birch and low
     * bushes between, two oaks carrying a bee nest on their south side; the trees of the rising ground round the grove.
     */
    private static void trees(SiteShaping shape, Nature nature, List<DemoSite.Rect> zones) {
        nature.trees(SiteShaping.irregular(WEST_SLOPE, 2, 6, shape.seed()), 4, 5.0, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        Random random = new Random(shape.seed() ^ 0x4ED6L);
        SiteShaping.Mask hedge = SiteShaping.irregular(HEDGE, 1, 5, shape.seed() ^ 0x4EDL);
        List<SiteShaping.Point> spots = SiteShaping.scatter(hedge, 11, 3.5, random);
        int nests = 0;
        for (int index = 0; index < spots.size(); index++) {
            SiteShaping.Point point = spots.get(index);
            if (index % 4 == 3) {
                nature.bush(point.x(), point.z(), Nature.Species.OAK, random);
                continue;
            }
            TreeType type = index % 5 == 1 ? TreeType.BIRCH : index % 3 == 0 ? TreeType.BIG_TREE : TreeType.TREE;
            if (!shape.plantTree(point.x(), point.z(), type)) {
                continue;
            }
            int ground = shape.ground(point.x(), point.z());
            Block trunk = shape.block(point.x(), ground + 3, point.z());
            Block side = shape.block(point.x(), ground + 3, point.z() + 1);
            if (nests < 2 && trunk.getType() == Material.OAK_LOG && side.getType().isAir()) {
                shape.set(point.x(), ground + 3, point.z() + 1, HomeCraft.facing(Material.BEE_NEST, BlockFace.SOUTH));
                nests++;
            }
        }
        SiteShaping.Mask east = SiteShaping.irregular(GROVE_EAST, 1, 5, shape.seed() ^ 0x0C4L);
        SiteShaping.Mask north = SiteShaping.irregular(GROVE_NORTH, 1, 5, shape.seed() ^ 0x0C7L);
        for (DemoSite.Rect zone : zones) {
            east.minus(zone);
            north.minus(zone);
        }
        nature.trees(east, 6, 4.5, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(north, 3, 5.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH));
    }

    /** The top ground block of a column at or below {@code from}, skipping roofs and eaves built over it. */
    private static int soil(SiteShaping shape, int x, int z, int from) {
        int y = from;
        while (y > from - 12 && !SiteShaping.groundBlock(shape.block(x, y, z))) {
            y--;
        }
        return y;
    }

    private static void clearAbove(SiteShaping shape, int x, int y, int z) {
        for (int dy = 0; dy <= 1; dy++) {
            Block block = shape.block(x, y + dy, z);
            if (SiteShaping.vegetation(block.getType())) {
                block.setType(Material.AIR, false);
            }
        }
    }
}
