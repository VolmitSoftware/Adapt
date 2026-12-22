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
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;

/**
 * An archery range in the grass west of the village, with two viewpoints. Home is the shooting line: the lane runs north
 * from it, level where the archers stand, then steps down with the ground to a lower strip; a line of three mismatched
 * butts crosses the range either side of the lane, with the forest edge behind. The hill viewpoint is a level spot on
 * the hillside west of the lane, with the crest and the mountain behind it. Only the patches the takes stand on are
 * level; the rest keeps the slope, grows long grass and flowers in drifts, and is bare only on the trails to and along
 * the butts and in front of them.
 */
public final class RangeDresser implements SiteDresser {
    private static final int REACH = 7;
    private static final double RELIEF = 0.6;
    private static final int BUTT_Z = -28;
    private static final DemoSite.Rect EDGE = new DemoSite.Rect(-14, -60, 14, -51);
    private static final DemoSite.Rect CREST = new DemoSite.Rect(-48, -16, -36, 10);
    private static final List<SiteShaping.Point> WALK = List.of(new SiteShaping.Point(-5, 6), new SiteShaping.Point(-6, -8),
            new SiteShaping.Point(-5, -18), new SiteShaping.Point(-8, BUTT_Z + 3));
    private static final List<SiteShaping.Point> ACROSS = List.of(new SiteShaping.Point(-8, BUTT_Z + 3), new SiteShaping.Point(0, BUTT_Z + 5),
            new SiteShaping.Point(8, BUTT_Z + 2));
    private static final List<SiteShaping.Point> UP_HILL = List.of(new SiteShaping.Point(-6, 4), new SiteShaping.Point(-12, 6),
            new SiteShaping.Point(-18, 4), new SiteShaping.Point(-22, 2));
    private static final DemoSite.Rect TOE = new DemoSite.Rect(-19, -16, -13, 17);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            FieldWork.removeTrees(shape, pad.rect().grow(REACH), pad.y() - 4, pad.y() + pad.clear() + 2);
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 3, pad.y() + pad.clear(), false);
        }
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> outside(cores, x, z));
        }
        // The hill's toe east of the hill pad comes down a block, so the west view from the shooting line clears it.
        FieldWork.capSoft(shape, TOE, 1, 1);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            FieldWork.removeTrees(shape, band.rect(), band.y1(), band.y2());
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
        }
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Rect core : cores) {
            keep.add(core.grow(1));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect());
        }
        keep.add(new DemoSite.Rect(-14, BUTT_Z - 7, 11, BUTT_Z + 4));
        keep.add(TOE.grow(1));
        FieldWork.ragSteps(shape, new DemoSite.Rect(-60, -64, 30, 30), keep, 0x2A2L);
        regrow(shape, nature, site, cores);
        FieldProps.trail(shape, NaturalPlan.meander(WALK, 1.5, 8.0, shape.seed() ^ 0x3A1L), shape.seed() ^ 0x3A1L);
        FieldProps.trail(shape, NaturalPlan.meander(ACROSS, 1.0, 6.0, shape.seed() ^ 0x3A2L), shape.seed() ^ 0x3A2L);
        FieldProps.trail(shape, NaturalPlan.meander(UP_HILL, 1.2, 6.0, shape.seed() ^ 0x3A3L), shape.seed() ^ 0x3A3L);
        butts(shape, nature);
        shootingLine(shape);
        hill(shape, nature, site, cores);
        nature.trees(SiteShaping.irregular(EDGE, 2, 6, shape.seed()), 9, 4.0,
                List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK, Nature.Species.DARK_OAK));
        lights(shape);
        keep.addAll(FieldWork.sightLines(site));
        FieldWork.despike(shape, new DemoSite.Rect(-60, -64, 30, 30), keep);
        FieldWork.screenRisers(shape, new DemoSite.Rect(-60, -64, 30, 30), keep, 0.5, 0x5C3L);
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

    /** Long grass and flowers in drifts round the pads, short grass on the lane and where the band cameras look across. */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> cores) {
        Nature.Flora mown = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.CORNFLOWER), List.of(30, 1, 1));
        List<DemoSite.Rect> sight = new ArrayList<>(FieldWork.sightLines(site));
        DemoSite.Box box = site.box();
        SiteShaping.Mask lens = new SiteShaping.Mask(new DemoSite.Rect(box.x1() - 16, box.z1() - 16, box.x2() + 16, box.z2() + 16));
        for (DemoSite.Rect line : sight) {
            for (int x = line.x1(); x <= line.x2(); x++) {
                for (int z = line.z1(); z <= line.z2(); z++) {
                    lens.put(x, z, true);
                }
            }
        }
        for (DemoSite.Rect core : cores) {
            lens.minus(core);
        }
        nature.flora(lens, 0.35, 4.0, mown);
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH, shape.seed());
            for (DemoSite.Rect core : cores) {
                apron.minus(core);
            }
            for (DemoSite.Rect line : sight) {
                apron.minus(line);
            }
            nature.flora(apron, 0.6, 4.0, null);
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.35, 4.0, mown);
        }
    }

    /**
     * The butt line across the range, out of the lane so the lane takes keep their run: on the west a wide stack of
     * bales with two faces, on the east a tall narrow stack with one, and further back on the west a single face on a
     * stump with a loose bale beside it. The ground in front of each is trodden bare where the arrows are pulled.
     */
    private static void butts(SiteShaping shape, Nature nature) {
        BlockData upright = FieldWork.axis(Material.HAY_BLOCK, Axis.Y);
        BlockData lying = FieldWork.axis(Material.HAY_BLOCK, Axis.X);
        for (int x = -10; x <= -8; x++) {
            int ground = shape.ground(x, BUTT_Z);
            clear(shape, x, ground, BUTT_Z);
            shape.set(x, ground + 1, BUTT_Z, upright);
            shape.set(x, ground + 2, BUTT_Z, x == -8 ? upright : lying);
            shape.set(x, ground + 1, BUTT_Z - 1, upright);
            if (x > -10) {
                shape.set(x, ground + 1, BUTT_Z + 1, Material.TARGET);
            }
        }
        for (int x = 8; x <= 9; x++) {
            int ground = shape.ground(x, BUTT_Z - 2);
            clear(shape, x, ground, BUTT_Z - 2);
            for (int dy = 1; dy <= 3; dy++) {
                shape.set(x, ground + dy, BUTT_Z - 2, dy == 3 && x == 9 ? lying : upright);
            }
            shape.set(x, ground + 2, BUTT_Z - 1, Material.TARGET);
            shape.set(x, ground + 1, BUTT_Z - 1, upright);
        }
        int stump = shape.ground(-13, BUTT_Z - 6);
        clear(shape, -13, stump, BUTT_Z - 6);
        shape.set(-13, stump + 1, BUTT_Z - 6, FieldWork.axis(Material.OAK_LOG, Axis.Y));
        shape.set(-13, stump + 2, BUTT_Z - 6, Material.TARGET);
        shape.set(-12, shape.ground(-12, BUTT_Z - 5) + 1, BUTT_Z - 5, FieldWork.axis(Material.HAY_BLOCK, Axis.Z));
        nature.trample(new SiteShaping.Point(-9, BUTT_Z + 3), 2.0);
        nature.trample(new SiteShaping.Point(8, BUTT_Z + 1), 1.8);
        nature.trample(new SiteShaping.Point(-13, BUTT_Z - 4), 1.5);
    }

    private static void clear(SiteShaping shape, int x, int ground, int z) {
        for (int dy = 1; dy <= 4; dy++) {
            FieldProps.clearPlant(shape, x, ground + dy, z);
        }
    }

    /** At the shooting line, west of the lane: a fletching table and the site's first prop cluster, where arrows are made. */
    private static void shootingLine(SiteShaping shape) {
        shape.set(-7, shape.ground(-7, 1) + 1, 1, Material.FLETCHING_TABLE);
        new BuildingKit(shape).cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), -8, 5, BlockFace.NORTH);
    }

    /**
     * The hill viewpoint: a few oaks and a spruce on the crest so the view west ends in trees and mountain rather than
     * sky, a fallen log and two boulders on the slope, and the site's second prop cluster.
     */
    private static void hill(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> cores) {
        SiteShaping.Mask crest = SiteShaping.irregular(CREST, 3, 6, shape.seed());
        for (DemoSite.Rect core : cores) {
            crest.minus(core.grow(4));
        }
        nature.trees(crest, 6, 5.0, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.SPRUCE, Nature.Species.BIRCH));
        FieldProps.fallenLog(shape, -41, -12, 5, Axis.X, Material.OAK_LOG, shape.seed() ^ 0x10AL);
        FieldProps.boulder(shape, -18, -15, 1.4, shape.seed() ^ 0xB01L);
        FieldProps.boulder(shape, -33, -19, 2.0, shape.seed() ^ 0xB02L);
        new BuildingKit(shape).cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), -33, -3, BlockFace.EAST);
    }

    /**
     * Night light: at the shooting line a lantern on a spare bale beside the start and a torch on a stake by each butt ahead,
     * so the targets show; on the hill a lantern on a barrel beside a plank seat by the start and a torch on a stake up the
     * slope ahead.
     */
    private static void lights(SiteShaping shape) {
        FieldProps.lanternOn(shape, -5, 1, FieldWork.axis(Material.HAY_BLOCK, Axis.Y));
        FieldProps.hayPile(shape, -6, 2, 1, shape.seed() ^ 0x4A3L);
        FieldProps.stakeTorch(shape, -11, BUTT_Z + 1, Material.BIRCH_FENCE);
        FieldProps.stakeTorch(shape, 10, BUTT_Z, Material.BIRCH_FENCE);
        FieldProps.lanternOn(shape, -30, -1, Material.BARREL.createBlockData());
        shape.set(-31, shape.ground(-31, -2) + 1, -2, FieldWork.stairs(Material.SPRUCE_STAIRS, BlockFace.WEST, false));
        FieldProps.stakeTorch(shape, -19, -14, Material.BIRCH_FENCE);
    }
}
