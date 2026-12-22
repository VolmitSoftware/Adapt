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
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;

/**
 * Open meadow between the pond to the north, the shepherd's pasture to the west and the mountain to the south-east, with
 * four viewpoints: home on the meadow, lake-bend and far-shore down in the wet lowland to the east, south-field on the
 * rise at the mountain's foot. Each viewpoint's pad is levelled to a flat core that eases into the terraces along an
 * organic outline, with long grass at its rim. Every start has something in front of it and trees behind it: a copse and
 * a boulder at home, a grove and a fallen log in the lowland, the far bank trees beyond far-shore, a lone oak and bales
 * on the south field. A cart track runs from the pasture gate past a small barn to the village, with foot trails to the
 * lowland and the south field; the ground is bare only on those, at the gate and at the barn door.
 */
public final class MeadowPlainsDresser implements SiteDresser {
    private static final int REACH = 7;
    private static final double RELIEF = 0.6;
    private static final DemoSite.Rect PASTURE = new DemoSite.Rect(-60, -34, -46, -14);
    private static final SiteShaping.Point PASTURE_GATE = new SiteShaping.Point(-46, -24);
    private static final DemoSite.Rect COPSE = new DemoSite.Rect(-82, -24, -63, 26);
    private static final DemoSite.Rect BARN_LOT = new DemoSite.Rect(-30, 0, -19, 10);
    /** Trees behind and beside each start, where the band cameras look and the first-person view finds a subject. */
    private static final DemoSite.Rect HOME_COPSE = new DemoSite.Rect(-25, -22, -14, 2);
    /** A stand of oaks beyond the north end of the home pad, far enough out to keep the long view north. */
    private static final DemoSite.Rect NORTH_STAND = new DemoSite.Rect(-12, -54, 12, -43);
    private static final DemoSite.Rect LOWLAND_GROVE = new DemoSite.Rect(26, -48, 42, -38);
    private static final DemoSite.Rect FAR_BANK = new DemoSite.Rect(48, -58, 66, -46);
    private static final List<SiteShaping.Point> TRACK = List.of(new SiteShaping.Point(-45, -24), new SiteShaping.Point(-38, -15),
            new SiteShaping.Point(-31, -4), new SiteShaping.Point(-27, 12), new SiteShaping.Point(-20, 28), new SiteShaping.Point(-9, 44));
    private static final List<SiteShaping.Point> TO_LAKE = List.of(new SiteShaping.Point(-12, 10), new SiteShaping.Point(4, 12),
            new SiteShaping.Point(18, 4), new SiteShaping.Point(26, 2));
    private static final List<SiteShaping.Point> TO_SHORE = List.of(new SiteShaping.Point(38, -14), new SiteShaping.Point(44, -18),
            new SiteShaping.Point(50, -22));
    private static final List<SiteShaping.Point> TO_FIELD = List.of(new SiteShaping.Point(-24, 18), new SiteShaping.Point(-14, 22),
            new SiteShaping.Point(-8, 24));

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        long seed = shape.seed();
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            FieldWork.removeTrees(shape, pad.rect().grow(REACH + 2), pad.y() - 4, pad.y() + pad.clear());
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), false);
        }
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> outside(cores, x, z));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            FieldWork.removeTrees(shape, band.rect(), band.y1(), band.y2());
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            FieldWork.capSoft(shape, band.rect(), band.y1() - 1, 3);
        }
        pasture(shape, nature);
        FieldProps.road(shape, NaturalPlan.meander(TRACK, 2.5, 12.0, seed ^ 0x7A6L), 0.6, 1.4, seed ^ 0x7A6L);
        FieldProps.trail(shape, NaturalPlan.meander(TO_LAKE, 2.0, 8.0, seed ^ 0x7A7L), seed ^ 0x7A7L);
        FieldProps.trail(shape, NaturalPlan.meander(TO_SHORE, 1.5, 6.0, seed ^ 0x7A8L), seed ^ 0x7A8L);
        FieldProps.trail(shape, NaturalPlan.meander(TO_FIELD, 1.5, 6.0, seed ^ 0x7A9L), seed ^ 0x7A9L);
        barn(shape, nature);
        regrow(shape, nature, site, cores);
        groves(shape, nature, site, cores);
        features(shape, nature);
        List<DemoSite.Rect> bare = new ArrayList<>(FieldWork.sightLines(site));
        for (DemoSite.Rect core : cores) {
            bare.add(core.grow(1));
        }
        bare.add(BARN_LOT.grow(2));
        FieldWork.despike(shape, new DemoSite.Rect(-70, -64, 72, 50), bare);
        FieldWork.screenRisers(shape, new DemoSite.Rect(-70, -64, 72, 50), bare, 0.5, 0x5C4L);
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    @Override
    public boolean buildsPens() {
        return true;
    }

    /**
     * Plains grass and flowers in drifts over every pad's outline, long grass thick at the rim; the flat cores get short
     * grass and the odd flower near the starts, and long grass in drifts further out where nobody stands.
     */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> cores) {
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.POPPY, Material.AZURE_BLUET, Material.OXEYE_DAISY),
                List.of(30, 1, 1, 1, 1));
        Nature.Flora rim = new Nature.Flora(List.of(Material.TALL_GRASS, Material.SHORT_GRASS, Material.OXEYE_DAISY, Material.CORNFLOWER),
                List.of(10, 8, 1, 1));
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH, shape.seed());
            for (DemoSite.Rect core : cores) {
                apron.minus(core);
            }
            for (DemoSite.CameraBand band : site.cameraBands()) {
                apron.minus(band.rect());
            }
            nature.flora(apron, 0.3, 5.0, null);
            nature.flora(apron, 0.25, 3.0, rim);
            SiteShaping.Mask near = new SiteShaping.Mask(pad.rect());
            SiteShaping.Mask far = SiteShaping.Mask.of(pad.rect());
            for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
                DemoSite.Rect start = new DemoSite.Rect(viewpoint.at().x() - 5, viewpoint.at().z() - 5, viewpoint.at().x() + 5, viewpoint.at().z() + 5);
                for (int x = start.x1(); x <= start.x2(); x++) {
                    for (int z = start.z1(); z <= start.z2(); z++) {
                        near.put(x, z, pad.rect().contains(x, z));
                    }
                }
                far.minus(start);
            }
            for (DemoSite.Rect line : FieldWork.sightLines(site)) {
                far.minus(line);
            }
            nature.flora(near, 0.4, 4.0, tufts);
            nature.flora(far, 0.22, 4.0, rim);
        }
    }

    /**
     * Trees behind each start, where the band cameras look and the first-person view swings to: a copse of oak and birch
     * west of home, a grove of oaks and a dark oak in the lowland north of lake-bend, the far bank trees north of
     * far-shore, a lone oak on the south field, and the copse beyond the pasture.
     */
    private static void groves(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> cores) {
        List<Nature.Species> mixed = List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH);
        nature.trees(clear(SiteShaping.irregular(HOME_COPSE, 3, 6, shape.seed()), site, cores).minus(BARN_LOT.grow(2)), 8, 4.0, mixed);
        nature.trees(clear(SiteShaping.irregular(NORTH_STAND, 2, 6, shape.seed() ^ 3L), site, cores), 6, 4.5,
                List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(clear(SiteShaping.irregular(LOWLAND_GROVE, 3, 6, shape.seed() ^ 1L), site, cores), 6, 4.5,
                List.of(Nature.Species.OAK, Nature.Species.DARK_OAK, Nature.Species.OAK));
        nature.trees(clear(SiteShaping.irregular(FAR_BANK, 3, 7, shape.seed() ^ 2L), site, cores), 8, 4.0,
                List.of(Nature.Species.BIRCH, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(COPSE, 3, 8, shape.seed()), 14, 4.5, mixed);
        shape.plantTree(-26, 26, TreeType.BIG_TREE);
        shape.plantTree(14, -48, TreeType.TREE);
        shape.plantTree(-31, -50, TreeType.TREE);
    }

    private static boolean outside(List<DemoSite.Rect> cores, int x, int z) {
        for (DemoSite.Rect core : cores) {
            if (core.contains(x, z)) {
                return false;
            }
        }
        return true;
    }

    private static SiteShaping.Mask clear(SiteShaping.Mask mask, DemoSite site, List<DemoSite.Rect> cores) {
        for (DemoSite.Rect core : cores) {
            mask.minus(core.grow(5));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            mask.minus(band.rect().grow(2));
        }
        return mask;
    }

    /**
     * Things in front of the starts: a boulder with berry bushes past the north-east corner of home, a boulder and a fallen birch in the
     * lowland ahead of lake-bend, a fallen oak ahead of far-shore, bales left at the south field's edge.
     */
    private static void features(SiteShaping shape, Nature nature) {
        FieldProps.boulder(shape, 14, -35, 1.8, shape.seed() ^ 0xB1L);
        for (int[] bush : new int[][] {{12, -33}, {16, -37}, {11, -36}}) {
            int ground = shape.ground(bush[0], bush[1]);
            FieldProps.clearPlant(shape, bush[0], ground + 1, bush[1]);
            org.bukkit.block.data.Ageable berries = (org.bukkit.block.data.Ageable) Material.SWEET_BERRY_BUSH.createBlockData();
            berries.setAge(2);
            shape.set(bush[0], ground + 1, bush[1], berries);
        }
        FieldProps.boulder(shape, 41, -27, 1.3, shape.seed() ^ 0xB2L);
        FieldProps.fallenLog(shape, 23, -36, 5, Axis.X, Material.BIRCH_LOG, shape.seed() ^ 0xF2L);
        FieldProps.fallenLog(shape, 56, -39, 4, Axis.X, Material.OAK_LOG, shape.seed() ^ 0xF3L);
        FieldProps.hayPile(shape, 12, 15, 4, shape.seed() ^ 0x4A2L);
        nature.trample(new SiteShaping.Point(12, 17), 1.8);
    }

    /** The pasture fence with a gate towards the meadow, a prop cluster and a trough at the gate. */
    private static void pasture(SiteShaping shape, Nature nature) {
        shape.clearVegetation(PASTURE.grow(1), -2, 12, true);
        FieldWork.fenceRing(shape, PASTURE, Material.OAK_FENCE, Material.OAK_FENCE_GATE, PASTURE_GATE);
        BlockData hay = FieldWork.axis(Material.HAY_BLOCK, Axis.Y);
        int[][] stack = {{-58, -32}, {-57, -32}, {-58, -31}};
        for (int[] cell : stack) {
            shape.set(cell[0], shape.ground(cell[0], cell[1]) + 1, cell[1], hay);
        }
        Levelled trough = (Levelled) Material.WATER_CAULDRON.createBlockData();
        trough.setLevel(trough.getMaximumLevel());
        shape.set(-48, shape.ground(-48, -29) + 1, -29, trough);
        shape.set(-48, shape.ground(-48, -28) + 1, -28, trough);
        new BuildingKit(shape).cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), -42, -31, BlockFace.EAST);
        nature.trample(new SiteShaping.Point(PASTURE_GATE.x() + 1, PASTURE_GATE.z()), 2.5);
    }

    /**
     * A small barn beside the track: the building kit picks its wood and roof from the site's ordinal, its footprint
     * inside the lot from the seed, so no other site has the same one. A prop cluster sits by the door and a lantern
     * hangs inside.
     */
    private static void barn(SiteShaping shape, Nature nature) {
        int floor = Integer.MIN_VALUE;
        for (int x = BARN_LOT.x1(); x <= BARN_LOT.x2(); x++) {
            for (int z = BARN_LOT.z1(); z <= BARN_LOT.z2(); z++) {
                floor = Math.max(floor, Math.min(shape.ground(x, z) + 1, 1));
            }
        }
        NaturalPlan.Building plan = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 0), BARN_LOT, shape.seed());
        FieldWork.removeTrees(shape, plan.footprint().grow(3), floor - 3, floor + 12);
        shape.clearVegetation(plan.footprint().grow(1), floor - 1, floor + 10, false);
        nature.pad(plan.footprint().grow(1), floor, 10, 4, null, 0.0, (x, z) -> true);
        BuildingKit kit = new BuildingKit(shape);
        DemoSite.Rect walls = kit.build(plan, floor, BlockFace.EAST, BuildingKit.Style.TIMBER);
        int top = floor + plan.wallHeight() - 1;
        int midZ = (walls.z1() + walls.z2()) / 2;
        for (int x = walls.x1() + 1; x < walls.x2(); x++) {
            shape.set(x, top, midZ, FieldWork.axis(BuildingKit.Wood.of(plan.wood()).log(), Axis.X));
        }
        nature.hangingLantern((walls.x1() + walls.x2()) / 2, top - 1, midZ);
        shape.set(walls.x1() + 1, floor, walls.z1() + 1, FieldWork.axis(Material.HAY_BLOCK, Axis.Y));
        shape.set(walls.x1() + 1, floor, walls.z2() - 1, FieldWork.axis(Material.HAY_BLOCK, Axis.Z));
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x2() + 2, walls.z2() + 1, BlockFace.EAST);
        nature.trample(new SiteShaping.Point(walls.x2() + 1, midZ), 2.5);
    }
}
