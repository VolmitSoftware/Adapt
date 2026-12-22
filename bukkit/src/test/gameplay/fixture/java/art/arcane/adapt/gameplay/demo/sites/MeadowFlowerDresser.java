package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.data.Orientable;

/**
 * A flower meadow in rolling plains between two lakes, with four viewpoints: home on the meadow, hill-foot under the
 * western hill, lakeside by the eastern water, south-rise on the low rise south-west. Each pad is level only where the
 * sets stand and eases into the meadow over a wide ragged outline, and the soil steps the levelling and the rolling
 * ground leave are broken so no lip runs straight. Flowers grow in drifts of one or two kinds that ignore the contours,
 * tall kinds only well away from the cameras. Oaks and birches stand in loose groves beyond each start where its band
 * cameras look, so each band sees its own trees, with lone trees between. Footpaths run from home to the other three.
 * Night light is different at every viewpoint and never on a post: a harvest heap with a jack o'lantern at home, a
 * cairn with candles at hill-foot, a fishing camp's fire at lakeside, an oak lean-to at south-rise.
 */
public final class MeadowFlowerDresser implements SiteDresser {
    private static final int REACH = 9;
    private static final int TALL_KEEP_OUT = 9;
    private static final int START_KEEP_OUT = 3;
    private static final DemoSite.Rect MEADOW = new DemoSite.Rect(-60, -72, 56, 52);
    private static final List<Material> FLOWERS = List.of(Material.CORNFLOWER, Material.AZURE_BLUET, Material.OXEYE_DAISY,
            Material.LILY_OF_THE_VALLEY, Material.WHITE_TULIP, Material.PINK_TULIP, Material.PEONY, Material.ALLIUM, Material.LILAC,
            Material.RED_TULIP, Material.POPPY, Material.ORANGE_TULIP, Material.DANDELION, Material.WILDFLOWERS);
    private static final List<SiteShaping.Point> TO_HILL = List.of(new SiteShaping.Point(-9, -2), new SiteShaping.Point(-18, -4),
            new SiteShaping.Point(-27, -9), new SiteShaping.Point(-34, -14));
    private static final List<SiteShaping.Point> TO_LAKE = List.of(new SiteShaping.Point(9, -10), new SiteShaping.Point(17, -20),
            new SiteShaping.Point(24, -30), new SiteShaping.Point(29, -36));
    private static final List<SiteShaping.Point> TO_RISE = List.of(new SiteShaping.Point(-6, 9), new SiteShaping.Point(-11, 12),
            new SiteShaping.Point(-17, 12));
    private static final Nature.Flora TRODDEN = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.AZURE_BLUET,
            Material.CORNFLOWER, Material.WILDFLOWERS), List.of(20, 2, 2, 1, 2));
    private static final List<Nature.Species> GROVE = List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH);
    private static final List<Material> ROCK = List.of(Material.ANDESITE, Material.MOSSY_COBBLESTONE, Material.STONE, Material.COBBLESTONE,
            Material.TUFF);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        long seed = shape.seed();
        for (DemoSite.Pad pad : site.pads()) {
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), true);
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, Nature.Cover.grassland(), 0.5, (x, z) -> true);
        }
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                WoodsTerrain.capGround(shape, band.rect(), band.y1() - 2, 3);
                shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            }
        }
        WoodsTerrain.seatCameras(shape, site);
        List<DemoSite.Rect> fixed = fixed(site);
        WoodsTerrain.soften(shape, SiteShaping.Mask.of(MEADOW), fixed, seed);
        WoodsTerrain.lipCover(shape, nature, SiteShaping.Mask.of(MEADOW), fixed, Nature.Species.OAK, seed);
        WoodsTerrain.lowerTallPlants(shape, MEADOW, -8, 12);
        nature.path(TO_HILL, 0.8, 2.0, 5.0);
        nature.path(TO_LAKE, 0.8, 2.0, 5.0);
        nature.path(TO_RISE, 0.7, 1.5, 3.0);
        groves(shape, nature, site, seed);
        flowers(shape, nature, site, fixed, seed);
        WoodsTerrain.boulder(shape, 21, 15, 2, ROCK, seed);
        WoodsTerrain.boulder(shape, -50, -46, 3, ROCK, seed ^ 0x9L);
        WoodsTerrain.boulder(shape, 14, -52, 2, ROCK, seed ^ 0xBL);
        lights(shape, nature, site, seed);
    }

    /** The ground nothing may reshape or plant over: pads, camera bands, set camera stands and sightlines. */
    private static List<DemoSite.Rect> fixed(DemoSite site) {
        List<DemoSite.Rect> fixed = new ArrayList<>(WoodsTerrain.cameraRects(site));
        for (DemoSite.Pad pad : site.pads()) {
            fixed.add(pad.rect().grow(1));
        }
        return fixed;
    }

    /**
     * Trees: for every band camera, a big oak or two and a loose grove of oaks and birches beyond the start where that
     * camera looks, so its frame has canopy rather than sky behind the actor; lone trees over the rest of the meadow so
     * the groves do not read as placed clumps.
     */
    private static void groves(SiteShaping shape, Nature nature, DemoSite site, long seed) {
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            int index = 0;
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                long bandSeed = seed ^ viewpoint.id().hashCode() ^ (index++ * 0x51EDL);
                SiteShaping.Mask near = WoodsTerrain.behind(site, viewpoint, band, 13, 22, 0.4, 2);
                for (SiteShaping.Point point : NaturalPlan.groves(near, 2, 8.0, bandSeed)) {
                    shape.plantTree(point.x(), point.z(), TreeType.BIG_TREE);
                }
                nature.trees(WoodsTerrain.behind(site, viewpoint, band, 13, 34, 0.55, 2), 6, 4.5, GROVE);
            }
        }
        SiteShaping.Mask open = SiteShaping.Mask.of(MEADOW);
        for (WoodsTerrain.Keep keep : WoodsTerrain.keeps(site)) {
            open.minus(keep.rect().grow(4));
        }
        nature.trees(open, 8, 16.0, GROVE);
    }

    /**
     * Flowers in drifts over the meadow, tall kinds only {@link #TALL_KEEP_OUT} columns clear of the pads and the camera
     * ground; thinner, short drifts nearer in; and a sparse cover on the levelled ground, none within
     * {@link #START_KEEP_OUT} of a start.
     */
    private static void flowers(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> fixed, long seed) {
        SiteShaping.Mask far = SiteShaping.Mask.of(MEADOW);
        SiteShaping.Mask near = new SiteShaping.Mask(MEADOW);
        for (DemoSite.Pad pad : site.pads()) {
            far.minus(pad.rect().grow(TALL_KEEP_OUT));
            DemoSite.Rect rim = pad.rect().grow(TALL_KEEP_OUT);
            for (int x = rim.x1(); x <= rim.x2(); x++) {
                for (int z = rim.z1(); z <= rim.z2(); z++) {
                    near.put(x, z, true);
                }
            }
        }
        for (DemoSite.Rect rect : fixed) {
            far.minus(rect.grow(2));
            near.minus(rect);
        }
        WoodsTerrain.drifts(shape, far, 0.45, 6.0, FLOWERS, 0.45, true, seed);
        WoodsTerrain.drifts(shape, near, 0.3, 5.0, FLOWERS, 0.55, false, seed);
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask core = SiteShaping.Mask.of(pad.rect());
            for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
                DemoSite.Cell at = viewpoint.at();
                core.minus(new DemoSite.Rect(at.x() - START_KEEP_OUT, at.z() - START_KEEP_OUT, at.x() + START_KEEP_OUT, at.z() + START_KEEP_OUT));
            }
            nature.flora(core, 0.16, 4.0, TRODDEN);
        }
    }

    /**
     * Night light, different at every viewpoint and set off to one side of the start: a harvest heap of hay with a jack
     * o'lantern at home, a mossy cairn with lit candles at hill-foot, a fishing camp's fire with a barrel at lakeside, an
     * oak lean-to at south-rise.
     */
    private static void lights(SiteShaping shape, Nature nature, DemoSite site, long seed) {
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            DemoSite.Cell at = viewpoint.at();
            switch (viewpoint.id()) {
                case "home" -> harvestHeap(shape, at.x() - 4, at.z() - 1);
                case "hill-foot" -> cairn(shape, at.x() - 4, at.z() + 1, seed);
                case "lakeside" -> {
                    nature.campfire(at.x() - 6, at.z() - 1, false);
                    nature.trample(new SiteShaping.Point(at.x() - 6, at.z() - 1), 2.0);
                    WoodsTerrain.barrelLantern(shape, at.x() - 5, at.z() - 3, seed);
                }
                default -> WoodsTerrain.leanTo(shape, at.x() - 3, at.z() + 4, Material.OAK_LOG, Material.OAK_SLAB, Material.BROWN_CARPET);
            }
        }
    }

    /** Two hay bales lying and one on end with a jack o'lantern on it: the end of a harvest, lit for the evening. */
    private static void harvestHeap(SiteShaping shape, int x, int z) {
        int y = shape.ground(x, z) + 1;
        Orientable lying = (Orientable) Material.HAY_BLOCK.createBlockData();
        lying.setAxis(org.bukkit.Axis.X);
        shape.set(x, y, z, Material.HAY_BLOCK);
        shape.set(x, y + 1, z, Material.JACK_O_LANTERN);
        int ly = shape.ground(x - 1, z) + 1;
        if (Math.abs(ly - y) <= 1) {
            shape.set(x - 1, ly, z, lying);
        }
        int sy = shape.ground(x, z + 1) + 1;
        if (Math.abs(sy - y) <= 1) {
            shape.set(x, sy, z + 1, lying);
        }
    }

    /** A low cairn of mossy stones with four lit candles on top, the kind left at a spot people meet. */
    private static void cairn(SiteShaping shape, int x, int z, long seed) {
        WoodsTerrain.boulder(shape, x, z, 2, ROCK, seed ^ 0xCA1L);
        int top = shape.ground(x, z);
        shape.set(x, top + 1, z, Material.CANDLE.createBlockData("[candles=4,lit=true]"));
    }
}
