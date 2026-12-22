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
 * Two working spots in the oak and birch forest, both on ground that was already level. Home is a woodcutter's clearing
 * under the hill: only the trees standing on the working ground and in front of the cameras were cut, so the forest
 * comes to within a few blocks of the work on every side and its canopy hangs into the band frames. A skid track runs
 * from the felling ground to a staggered log stack under the trees to the west, stumps stand where trees were cut, and a
 * fallen birch lies among the trunks. Streamside is a smaller opening on the flat bank east of the stream, reached by a
 * game trail from home, with a mossy boulder and a fallen oak by the water. The hill's soil steps are broken so their
 * lips wander, more oaks stand on the slope north of each start where the actors face, and the forest floor keeps its
 * ferns, bushes and litter under the trees; the working ground gets grass tufts, ferns and the odd bush.
 */
public final class ForestDresser implements SiteDresser {
    private static final int REACH = 5;
    private static final SiteShaping.Point STACK = new SiteShaping.Point(-12, -3);
    private static final List<SiteShaping.Point> SKID = List.of(new SiteShaping.Point(-1, -7), new SiteShaping.Point(-6, -6),
            new SiteShaping.Point(-10, -4));
    private static final List<SiteShaping.Point> TRAIL = List.of(new SiteShaping.Point(-7, 3), new SiteShaping.Point(-13, 1),
            new SiteShaping.Point(-19, -4), new SiteShaping.Point(-24, -9), new SiteShaping.Point(-27, -12));
    private static final Nature.Flora FLOOR = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.FERN, Material.LEAF_LITTER, Material.BUSH,
            Material.LARGE_FERN, Material.BROWN_MUSHROOM, Material.TALL_GRASS), List.of(40, 16, 10, 7, 4, 2, 5));
    private static final Nature.Flora EDGE = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.FERN, Material.TALL_GRASS, Material.BUSH,
            Material.LARGE_FERN), List.of(30, 18, 12, 8, 5));
    private static final Nature.Flora TRODDEN = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.FERN, Material.BUSH), List.of(12, 4, 1));
    private static final List<Nature.Species> AHEAD = List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH);
    private static final List<Material> STONES = List.of(Material.MOSSY_COBBLESTONE, Material.ANDESITE, Material.COBBLESTONE, Material.STONE,
            Material.MOSSY_COBBLESTONE);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        long seed = shape.seed();
        SiteShaping.Mask clearing = new SiteShaping.Mask(WoodsTerrain.area(site, 12));
        List<WoodsTerrain.Felled> felled = WoodsTerrain.fell(shape, clearing, -6, 16, WoodsTerrain.keeps(site));
        for (DemoSite.Pad pad : site.pads()) {
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), true);
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, Nature.Cover.woodland(), 0.7, (x, z) -> true);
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
        WoodsTerrain.lipCover(shape, nature, SiteShaping.Mask.of(WoodsTerrain.area(site, 10)), fixed, Nature.Species.OAK, seed);
        nature.path(SKID, 0.9, 1.0, 3.0);
        nature.path(TRAIL, 0.7, 2.0, 5.0);
        stumps(shape, site, felled, seed);
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            nature.trees(WoodsTerrain.ahead(site, viewpoint, 10, 26, 0.55, 2), 5, 4.0, AHEAD);
        }
        WoodsTerrain.logStack(shape, STACK.x(), STACK.z(), false, 2, Material.OAK_LOG, seed);
        nature.trample(new SiteShaping.Point(STACK.x() + 2, STACK.z() + 1), 2.0);
        WoodsTerrain.fallenTrunk(shape, -14, 9, 5, true, -1, 3, Material.BIRCH_LOG, seed);
        WoodsTerrain.boulder(shape, -38, -25, 3, STONES, seed);
        WoodsTerrain.fallenTrunk(shape, -39, -4, 4, false, 1, 2, Material.OAK_LOG, seed ^ 0x2L);
        WoodsTerrain.boulder(shape, 14, -14, 2, STONES, seed ^ 0x7L);
        floor(nature, site, fixed);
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
     * The forest floor: ferns, bushes, litter and tufts in drifts under the trees; tall grass and ferns thicker where the
     * light comes in at the clearing rims; the levelled ground only tufts and the odd fern.
     */
    private static void floor(Nature nature, DemoSite site, List<DemoSite.Rect> fixed) {
        SiteShaping.Mask under = SiteShaping.Mask.of(WoodsTerrain.area(site, 10));
        SiteShaping.Mask rims = new SiteShaping.Mask(WoodsTerrain.area(site, 10));
        for (DemoSite.Pad pad : site.pads()) {
            DemoSite.Rect rim = pad.rect().grow(REACH + 3);
            for (int x = rim.x1(); x <= rim.x2(); x++) {
                for (int z = rim.z1(); z <= rim.z2(); z++) {
                    rims.put(x, z, true);
                }
            }
            under.minus(rim);
        }
        for (DemoSite.Rect rect : fixed) {
            under.minus(rect);
            rims.minus(rect);
        }
        nature.flora(under, 0.4, 5.0, FLOOR);
        nature.flora(rims, 0.32, 3.5, EDGE);
        for (DemoSite.Pad pad : site.pads()) {
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.26, 3.0, TRODDEN);
        }
    }

    /** Stumps where felled trees stood, outside the work zones and the camera stands; the rest were grubbed out. */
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
            if (!kept && NaturalPlan.hash(seed ^ 0x5707L, tree.x(), tree.z()) < 0.8) {
                WoodsTerrain.stump(shape, tree, seed);
            }
        }
    }
}
