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
import org.bukkit.TreeType;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Slab;

/**
 * The country south of the plains village, with three places to run north from. Home is the village road on the low
 * ridge, where it leaves an old oak grove: a cart road of uneven width with potholes, grass pushing in at its edges,
 * long enough to sprint. Field is the farm track in the lowland east of the ridge, two wheel ruts between a wheat strip
 * and a potato strip, a scarecrow at the field edge. Shore is the fisherman's walk along the lake below the ridge to the
 * west, falling a block now and then towards the village, with a short plank jetty at the inlet. A ragged hedge parts
 * the road verge from the crops.
 */
public final class RoadDresser implements SiteDresser {
    private static final int REACH = 7;
    private static final double RELIEF = 0.6;
    private static final List<SiteShaping.Point> ROAD = List.of(new SiteShaping.Point(1, 16), new SiteShaping.Point(0, 4),
            new SiteShaping.Point(1, -10), new SiteShaping.Point(2, -24), new SiteShaping.Point(0, -38), new SiteShaping.Point(1, -52),
            new SiteShaping.Point(-1, -64), new SiteShaping.Point(1, -76), new SiteShaping.Point(0, -88));
    private static final List<SiteShaping.Point> SOUTH = List.of(new SiteShaping.Point(1, 14), new SiteShaping.Point(3, 24),
            new SiteShaping.Point(4, 34));
    private static final List<SiteShaping.Point> TRACK = List.of(new SiteShaping.Point(23, 12), new SiteShaping.Point(23, 0),
            new SiteShaping.Point(24, -16), new SiteShaping.Point(23, -34), new SiteShaping.Point(22, -50), new SiteShaping.Point(19, -62),
            new SiteShaping.Point(12, -70));
    private static final List<SiteShaping.Point> SHORE = List.of(new SiteShaping.Point(-15, 2), new SiteShaping.Point(-17, -10),
            new SiteShaping.Point(-17, -24), new SiteShaping.Point(-19, -38), new SiteShaping.Point(-19, -52), new SiteShaping.Point(-14, -64),
            new SiteShaping.Point(-6, -76));
    /** Oaks and birches on the bank between the shore and the road, kept off the road's north view. */
    private static final DemoSite.Rect BANK = new DemoSite.Rect(-15, -34, -9, -22);
    /** The old grove at the road's south end. */
    private static final List<DemoSite.Rect> GROVE = List.of(new DemoSite.Rect(9, 4, 14, 16), new DemoSite.Rect(-13, 4, -8, 15),
            new DemoSite.Rect(-9, 17, -3, 25), new DemoSite.Rect(7, 17, 13, 25));
    private static final List<SiteShaping.Point> BIG_OAKS = List.of(new SiteShaping.Point(13, 10), new SiteShaping.Point(-5, 21),
            new SiteShaping.Point(10, 21));
    /** The ridge just west of the home start, which a pad blend would build into a bank. */
    private static final DemoSite.Rect RIDGE = new DemoSite.Rect(-7, -6, -4, 8);
    /** Where the runway set's follow camera starts at each place, kept to short grass so none stands in front of the lens. */
    private static final List<DemoSite.Rect> FOLLOW = List.of(new DemoSite.Rect(1, 2, 7, 10), new DemoSite.Rect(24, 4, 30, 12),
            new DemoSite.Rect(-16, -7, -10, 1));
    private static final DemoSite.Rect WHEAT = new DemoSite.Rect(14, -50, 19, -4);
    private static final DemoSite.Rect POTATOES = new DemoSite.Rect(27, -44, 31, -6);
    private static final int HEDGE_X = 11;

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        long seed = shape.seed();
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            FieldWork.removeTrees(shape, pad.rect().grow(REACH), pad.y() - 4, pad.y() + pad.clear() + 4);
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 3, pad.y() + pad.clear(), false);
        }
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> outside(cores, x, z));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            FieldWork.removeTrees(shape, band.rect(), band.y1(), band.y2() + 4);
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            FieldWork.capSoft(shape, band.rect(), band.y1() - 1, 2);
        }
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Rect core : cores) {
            keep.add(core.grow(1));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect());
        }
        keep.add(new DemoSite.Rect(WHEAT.x1() - 1, WHEAT.z1() - 1, POTATOES.x2() + 2, POTATOES.z2() + 1));
        FieldWork.ragSteps(shape, new DemoSite.Rect(-50, -90, 46, 30), keep, 0x2A3L);
        // Humps in front of the home start come down to the road's level, so the view north runs along the road to the village.
        FieldWork.capGround(shape, SiteShaping.Mask.of(new DemoSite.Rect(-20, -64, 20, -10)),
                (x, z) -> Math.abs(x + 0.5) <= -z * 0.29 + 1.5 ? 0 : 64);
        FieldWork.capSoft(shape, RIDGE, -1, 2);
        crops(shape);
        regrow(shape, nature, site, cores);
        FieldProps.road(shape, NaturalPlan.meander(ROAD, 1.6, 22.0, seed ^ 0x40ADL), 0.9, 2.1, seed ^ 0x40ADL);
        FieldProps.road(shape, NaturalPlan.meander(SOUTH, 1.5, 9.0, seed ^ 0x50L), 0.7, 1.4, seed ^ 0x50L);
        FieldProps.ruts(shape, NaturalPlan.meander(TRACK, 1.0, 16.0, seed ^ 0x7AL), 2, seed ^ 0x7AL);
        FieldProps.road(shape, NaturalPlan.meander(SHORE, 1.2, 10.0, seed ^ 0x5B0L), 0.5, 1.2, seed ^ 0x5B0L);
        trees(shape, nature, cores);
        hedge(shape, nature);
        field(shape, nature);
        jetty(shape);
        lights(shape);
        List<DemoSite.Rect> bare = new ArrayList<>(keep);
        bare.addAll(FieldWork.sightLines(site));
        bare.addAll(FOLLOW);
        FieldWork.despike(shape, new DemoSite.Rect(-50, -90, 46, 30), bare);
        FieldWork.screenRisers(shape, new DemoSite.Rect(-50, -90, 46, 30), bare, 0.55, 0x5C2L);
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    private static boolean outside(List<DemoSite.Rect> cores, int x, int z) {
        for (DemoSite.Rect core : cores) {
            if (core.contains(x, z)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Verges of long grass and flowers in drifts. The road pad carries the same plains cover as its verge at a lower
     * density, so the road runs through grass rather than down a mown strip; short grass only where a camera looks
     * across at the actor.
     */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> cores) {
        Nature.Flora mown = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION), List.of(20, 1));
        Nature.Flora verge = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.FERN, Material.OXEYE_DAISY, Material.CORNFLOWER,
                Material.DANDELION), List.of(30, 3, 2, 1, 1));
        List<DemoSite.Rect> sight = new ArrayList<>(FieldWork.sightLines(site));
        sight.addAll(FOLLOW);
        DemoSite.Box box = site.box();
        SiteShaping.Mask lens = new SiteShaping.Mask(new DemoSite.Rect(box.x1() - 16, box.z1() - 16, box.x2() + 16, box.z2() + 16));
        for (DemoSite.Rect line : sight) {
            for (int x = line.x1(); x <= line.x2(); x++) {
                for (int z = line.z1(); z <= line.z2(); z++) {
                    lens.put(x, z, true);
                }
            }
        }
        nature.flora(lens, 0.25, 4.0, mown);
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH + 3, shape.seed());
            SiteShaping.Mask core = SiteShaping.Mask.of(pad.rect());
            for (DemoSite.Rect line : sight) {
                apron.minus(line);
                core.minus(line);
            }
            nature.flora(apron, 0.5, 4.0, null);
            nature.flora(core, 0.3, 3.0, verge);
        }
    }

    /**
     * The old grove the road leaves at its south end, which the home band camera sees behind the actor; a stand of oaks
     * and birches on the bank below the road; a lone wind-bent oak and a boulder out on the lowland east of the track.
     */
    private static void trees(SiteShaping shape, Nature nature, List<DemoSite.Rect> cores) {
        SiteShaping.Mask bank = SiteShaping.irregular(BANK, 2, 5, shape.seed());
        for (DemoSite.Rect core : cores) {
            bank.minus(core.grow(3));
        }
        nature.trees(bank, 5, 4.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.BIRCH));
        for (SiteShaping.Point oak : BIG_OAKS) {
            shape.plantTree(oak.x(), oak.z(), TreeType.BIG_TREE);
        }
        for (DemoSite.Rect wing : GROVE) {
            SiteShaping.Mask mask = SiteShaping.irregular(wing, 1, 4, shape.seed() ^ wing.hashCode());
            for (DemoSite.Rect core : cores) {
                mask.minus(core.grow(2));
            }
            nature.trees(mask, 3, 3.5, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK, Nature.Species.DARK_OAK));
        }
        nature.flora(SiteShaping.Mask.of(BANK.grow(3)), 0.3, 4.0, new Nature.Flora(
                List.of(Material.SHORT_GRASS, Material.FERN, Material.TALL_GRASS, Material.POPPY), List.of(10, 3, 3, 1)));
        shape.plantTree(38, -26, TreeType.TREE);
        FieldProps.boulder(shape, 36, -40, 1.6, shape.seed() ^ 0xB0L);
        FieldProps.fallenLog(shape, -11, -40, 4, Axis.Z, Material.BIRCH_LOG, shape.seed() ^ 0xF1L);
    }

    /** Two crop strips either side of the farm track, each on its own level with a ditch so every cell stays wet. */
    private static void crops(SiteShaping shape) {
        strip(shape, WHEAT, 20, Material.WHEAT, 0x51L, true);
        strip(shape, POTATOES, 32, Material.POTATOES, 0x52L, false);
    }

    private static void strip(SiteShaping shape, DemoSite.Rect rect, int ditchX, Material crop, long salt, boolean corner) {
        int level = Integer.MAX_VALUE;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                level = Math.min(level, shape.ground(x, z));
            }
        }
        int depth = rect.z2() - rect.z1();
        shape.clearVegetation(new DemoSite.Rect(Math.min(rect.x1(), ditchX) - 1, rect.z1() - 1, Math.max(rect.x2(), ditchX) + 1, rect.z2() + 1),
                level - 3, level + 6, false);
        for (int x = Math.min(rect.x1(), ditchX); x <= Math.max(rect.x2(), ditchX); x++) {
            int north = rect.z1() + (int) Math.round(SiteShaping.noise(shape.seed() ^ salt, x / 1.7, 0.5) * 3.0);
            int south = rect.z2() - (int) Math.round(SiteShaping.noise(shape.seed() ^ salt ^ 0x9L, x / 1.7, 2.5) * 3.0);
            for (int z = rect.z1() - 1; z <= rect.z2() + 1; z++) {
                boolean ditch = x == ditchX;
                boolean inCrop = !ditch && x >= rect.x1() && x <= rect.x2() && z >= north && z <= south
                        && !(corner && x <= rect.x1() + 1 && z <= rect.z1() + depth / 8);
                boolean inDitch = ditch && z >= rect.z1() && z <= rect.z2();
                int ground = shape.ground(x, z);
                if (!inCrop && !inDitch) {
                    if (ground < level && (x == ditchX || Math.abs(x - ditchX) == 1 || z == rect.z1() - 1 || z == rect.z2() + 1)) {
                        for (int y = ground + 1; y <= level; y++) {
                            shape.set(x, y, z, y == level ? Material.GRASS_BLOCK : Material.DIRT);
                        }
                    }
                    continue;
                }
                for (int y = ground + 1; y < level; y++) {
                    shape.set(x, y, z, Material.DIRT);
                }
                for (int y = level + 1; y <= Math.max(ground, level) + 2; y++) {
                    shape.set(x, y, z, Material.AIR);
                }
                if (inDitch) {
                    shape.set(x, level - 1, z, Material.DIRT);
                    shape.set(x, level, z, Material.WATER);
                    continue;
                }
                Farmland soil = (Farmland) Material.FARMLAND.createBlockData();
                soil.setMoisture(soil.getMaximumMoisture());
                shape.set(x, level, z, soil);
                Ageable plant = (Ageable) crop.createBlockData();
                double ripe = SiteShaping.noise(shape.seed() ^ salt ^ 0xA6EL, x / 3.0, z / 5.0);
                plant.setAge(ripe < 0.25 ? plant.getMaximumAge() - 2 : plant.getMaximumAge());
                shape.set(x, level + 1, z, plant);
            }
        }
        for (int z = rect.z1(); z <= rect.z2(); z++) {
            for (int dx : new int[] {-1, 1}) {
                int x = ditchX + dx;
                if (shape.block(x, level, z).getType().isAir()) {
                    shape.set(x, level, z, Material.GRASS_BLOCK);
                }
            }
        }
    }

    /**
     * A hedge between the road verge and the wheat: persistent oak leaves one or two high on a line that wanders with
     * the ground, broken by gaps, with low bushes and an oak grown out of it.
     */
    private static void hedge(SiteShaping shape, Nature nature) {
        Leaves leaves = (Leaves) Material.OAK_LEAVES.createBlockData();
        leaves.setPersistent(true);
        long seed = shape.seed() ^ 0x1L;
        for (int z = -30; z <= 4; z++) {
            int x = HEDGE_X + (int) Math.round((SiteShaping.noise(seed, 0.5, z / 11.0) - 0.5) * 3.0);
            double gap = SiteShaping.noise(seed, 3.5, z / 4.0);
            if (gap < 0.18) {
                continue;
            }
            int ground = shape.ground(x, z);
            FieldProps.clearPlant(shape, x, ground + 1, z);
            shape.set(x, ground + 1, z, leaves);
            if (gap > 0.5) {
                shape.set(x, ground + 2, z, leaves);
            }
            if (gap > 0.75) {
                shape.set(x + 1, shape.ground(x + 1, z) + 1, z, leaves);
            }
        }
        nature.bush(HEDGE_X + 1, -20, Nature.Species.OAK, shape.random());
        nature.bush(HEDGE_X + 1, -11, Nature.Species.BIRCH, shape.random());
        shape.plantTree(HEDGE_X + 1, -28, TreeType.TREE);
    }

    /**
     * The farm end of the track: bales left at the track side where the cart was loaded, the site's two prop clusters by
     * the wheat ditch and at the shore path's head, and the ground worn where the cart turns in from the lane.
     */
    private static void field(SiteShaping shape, Nature nature) {
        FieldProps.hayPile(shape, 29, -2, 5, shape.seed() ^ 0x4A1L);
        BuildingKit kit = new BuildingKit(shape);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), 16, 9, BlockFace.EAST);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), -25, -2, BlockFace.NORTH);
        nature.trample(new SiteShaping.Point(23, 8), 2.6);
        nature.trample(new SiteShaping.Point(21, -52), 2.2);
    }

    /** A short spruce jetty out into the inlet below the bank, with a barrel at its end. */
    private static void jetty(SiteShaping shape) {
        int water = shape.surface(-23, -18);
        Slab deck = (Slab) Material.SPRUCE_SLAB.createBlockData();
        deck.setType(Slab.Type.TOP);
        for (int x = -24; x >= -27; x--) {
            for (int z = -19; z <= -18; z++) {
                if (shape.block(x, water, z).isLiquid()) {
                    shape.set(x, water, z, deck);
                }
            }
        }
        BlockData post = FieldWork.axis(Material.SPRUCE_LOG, Axis.Y);
        for (int[] cell : new int[][] {{-25, -20}, {-27, -17}}) {
            for (int y = water - 2; y <= water; y++) {
                if (shape.block(cell[0], y, cell[1]).isLiquid()) {
                    shape.set(cell[0], y, cell[1], post);
                }
            }
        }
        shape.set(-26, water + 1, -19, Material.BARREL);
    }

    /**
     * Night light at each place, the kind a villager or farmer leaves out: at home a lantern on a field-stone marker
     * beside the start and torches on stakes along the road ahead; on the track a lantern on a bale by the pile and a
     * scarecrow with a jack o'lantern head at the field edge ahead; on the shore a lantern on a barrel by a fisherman's seat and a
     * torch on a stake at the water ahead.
     */
    private static void lights(SiteShaping shape) {
        FieldProps.lanternOn(shape, -4, 1, Material.MOSSY_COBBLESTONE_WALL.createBlockData());
        FieldProps.stakeTorch(shape, -4, -11, Material.OAK_FENCE);
        FieldProps.stakeTorch(shape, 5, -27, Material.OAK_FENCE);
        FieldProps.stakeTorch(shape, -4, -45, Material.OAK_FENCE);
        FieldProps.lanternOn(shape, 26, 0, FieldWork.axis(Material.HAY_BLOCK, Axis.Z));
        FieldProps.scarecrow(shape, 27, -12, BlockFace.WEST);
        FieldProps.stakeTorch(shape, 26, -31, Material.SPRUCE_FENCE);
        FieldProps.lanternOn(shape, -13, -10, Material.BARREL.createBlockData());
        org.bukkit.block.data.Directional lying = (org.bukkit.block.data.Directional) Material.BARREL.createBlockData();
        lying.setFacing(BlockFace.EAST);
        shape.set(-12, shape.ground(-12, -11) + 1, -11, lying);
        shape.set(-13, shape.ground(-13, -12) + 1, -12, FieldWork.stairs(Material.SPRUCE_STAIRS, BlockFace.EAST, false));
        FieldProps.stakeTorch(shape, -20, -22, Material.SPRUCE_FENCE);
        FieldProps.stakeTorch(shape, -21, -40, Material.SPRUCE_FENCE);
    }
}
