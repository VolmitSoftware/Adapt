package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;

/**
 * Four openings in the birch forest above the river, each on ground that was already level: home on the bluff, the
 * riverbank terrace halfway down to the water, the dell in the hollow west of home, and the valley floor south-west.
 * Only the trees standing on the working ground and in front of the cameras were felled, so the birches stand close
 * round every opening and their stumps are scattered where they fell, not lined up. The soil steps of the bluff, the
 * dell wall and the valley sides are broken so their lips wander, with weathered faces where they drop more than a
 * block. Footpaths wind from home to the other three between the trunks. Each opening has its own night light, set off
 * to one side: a lantern on a rock at home, a plank lean-to at the riverbank, a campfire in the dell, a barrel cache in
 * the valley, and torches on a trunk at the far side of each opening.
 */
public final class MeadowBirchDresser implements SiteDresser {
    private static final int REACH = 6;
    private static final List<SiteShaping.Point> TO_RIVER = List.of(new SiteShaping.Point(6, 3), new SiteShaping.Point(15, 0),
            new SiteShaping.Point(22, -6), new SiteShaping.Point(27, -12));
    private static final List<SiteShaping.Point> TO_DELL = List.of(new SiteShaping.Point(-6, -6), new SiteShaping.Point(-18, -8),
            new SiteShaping.Point(-30, -10), new SiteShaping.Point(-40, -9), new SiteShaping.Point(-45, -7));
    private static final List<SiteShaping.Point> TO_VALLEY = List.of(new SiteShaping.Point(-2, 10), new SiteShaping.Point(-8, 15),
            new SiteShaping.Point(-14, 17), new SiteShaping.Point(-20, 18), new SiteShaping.Point(-24, 17));
    private static final Nature.Flora TRODDEN = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.WILDFLOWERS, Material.FERN),
            List.of(12, 3, 1));
    private static final List<Material> BLOOMS = List.of(Material.LILY_OF_THE_VALLEY, Material.OXEYE_DAISY, Material.WILDFLOWERS,
            Material.DANDELION);
    private static final List<Nature.Species> BACKDROP = List.of(Nature.Species.BIRCH, Nature.Species.BIRCH, Nature.Species.BIRCH,
            Nature.Species.OAK);
    private static final List<Material> ROCK = List.of(Material.MOSSY_COBBLESTONE, Material.ANDESITE, Material.COBBLESTONE, Material.STONE);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        long seed = shape.seed();
        SiteShaping.Mask clearing = new SiteShaping.Mask(WoodsTerrain.area(site, 12));
        List<WoodsTerrain.Felled> felled = WoodsTerrain.fell(shape, clearing, -14, 14, WoodsTerrain.keeps(site));
        for (DemoSite.Pad pad : site.pads()) {
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), true);
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, Nature.Cover.woodland(), 0.6, (x, z) -> true);
        }
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                WoodsTerrain.capGround(shape, band.rect(), band.y1() - 2, 2);
                shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
                WoodsTerrain.lowerTallPlants(shape, band.rect(), band.y1() - 2, band.y2() + 1);
            }
        }
        WoodsTerrain.seatCameras(shape, site);
        List<DemoSite.Rect> fixed = fixed(site);
        WoodsTerrain.soften(shape, SiteShaping.Mask.of(WoodsTerrain.area(site, 10)), fixed, seed);
        WoodsTerrain.lipCover(shape, nature, SiteShaping.Mask.of(WoodsTerrain.area(site, 10)), fixed, Nature.Species.BIRCH, seed);
        nature.path(TO_RIVER, 0.8, 1.5, 4.0);
        nature.path(TO_DELL, 0.8, 2.0, 5.0);
        nature.path(TO_VALLEY, 0.7, 1.5, 4.0);
        backdrops(nature, site);
        stumps(shape, site, felled, seed);
        WoodsTerrain.fallenTrunk(shape, -20, -21, 4, true, 1, 2, Material.BIRCH_LOG, seed);
        WoodsTerrain.fallenTrunk(shape, 15, 18, 4, false, -1, 3, Material.BIRCH_LOG, seed ^ 0x3L);
        WoodsTerrain.fallenTrunk(shape, -45, 22, 5, true, -1, 2, Material.BIRCH_LOG, seed ^ 0x5L);
        WoodsTerrain.boulder(shape, -38, 8, 3, ROCK, seed ^ 0x11L);
        WoodsTerrain.boulder(shape, 22, -28, 2, ROCK, seed ^ 0x13L);
        floor(shape, nature, site, fixed, seed);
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
     * The birch floor: the biome's plants in drifts under the trees and over the opening rims, a sparse drift of lily of
     * the valley, daisies and wildflowers where the light comes in, and only tufts on the levelled ground.
     */
    private static void floor(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> fixed, long seed) {
        SiteShaping.Mask open = SiteShaping.Mask.of(WoodsTerrain.area(site, 10));
        SiteShaping.Mask rims = new SiteShaping.Mask(WoodsTerrain.area(site, 10));
        for (DemoSite.Pad pad : site.pads()) {
            DemoSite.Rect rim = pad.rect().grow(REACH + 4);
            for (int x = rim.x1(); x <= rim.x2(); x++) {
                for (int z = rim.z1(); z <= rim.z2(); z++) {
                    rims.put(x, z, true);
                }
            }
        }
        for (DemoSite.Rect rect : fixed) {
            open.minus(rect);
            rims.minus(rect);
        }
        WoodsTerrain.drifts(shape, rims, 0.1, 6.0, BLOOMS, 0.0, false, seed ^ 0xB10L);
        nature.flora(open, 0.36, 4.5, null);
        for (DemoSite.Pad pad : site.pads()) {
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.14, 3.0, TRODDEN);
        }
    }

    /** A few more birches beyond each start where a band camera looks, so the trunks close the frame behind the actor. */
    private static void backdrops(Nature nature, DemoSite site) {
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                nature.trees(WoodsTerrain.behind(site, viewpoint, band, 11, 24, 0.45, 2), 4, 3.5, BACKDROP);
            }
        }
    }

    /** Stumps where felled trees stood, outside the work zones and the camera stands, about two in three. */
    private static void stumps(SiteShaping shape, DemoSite site, List<WoodsTerrain.Felled> felled, long seed) {
        List<DemoSite.Rect> clear = new ArrayList<>(WoodsTerrain.cameraRects(site));
        for (DemoSite.Pad pad : site.pads()) {
            clear.add(pad.rect().grow(DemoSite.WORK_ZONE_GROWTH + 1));
        }
        for (WoodsTerrain.Felled tree : felled) {
            boolean kept = false;
            for (DemoSite.Rect rect : clear) {
                kept |= rect.contains(tree.x(), tree.z());
            }
            if (!kept && NaturalPlan.hash(seed ^ 0x5707L, tree.x(), tree.z()) < 0.65) {
                WoodsTerrain.stump(shape, tree, seed);
            }
        }
    }

    /**
     * Night light, different at every opening and never on a post: a lantern on a mossy rock west of the home start,
     * a plank lean-to with a hung lantern west of the riverbank start, a campfire south-west of the dell start, a
     * barrel cache south-west of the valley start, and torches on a trunk across each opening so the far side of the
     * frame is not black.
     */
    private static void lights(SiteShaping shape, Nature nature, DemoSite site, long seed) {
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            DemoSite.Cell at = viewpoint.at();
            switch (viewpoint.id()) {
                case "home" -> WoodsTerrain.rockLantern(shape, at.x() - 4, at.z(), ROCK, seed);
                case "riverbank" -> WoodsTerrain.leanTo(shape, at.x() - 5, at.z() + 1, Material.BIRCH_PLANKS, Material.BIRCH_SLAB, Material.GREEN_CARPET);
                case "dell" -> {
                    nature.campfire(at.x() - 3, at.z() + 2, false);
                    nature.trample(new SiteShaping.Point(at.x() - 3, at.z() + 2), 2.0);
                }
                default -> WoodsTerrain.barrelLantern(shape, at.x() - 3, at.z() + 2, seed);
            }
            WoodsTerrain.trunkTorches(shape, at.x() + 1, at.z() - 17, 6, 1);
        }
    }
}
