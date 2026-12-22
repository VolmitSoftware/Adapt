package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;

/**
 * crimson: two clearings in the crimson forest. Fungi whose stems stand where the stage works are felled whole, so no cap
 * is left hanging; the rest of the forest stays, its caps carrying shroomlights and weeping vines. The floor rolls in
 * low swells and hollows with netherrack showing through the nylium and roots in drifts. Home is the clearing at the
 * anchor, looking north up the wooded slope, whose ledges are knocked ragged. grove is east of it at the foot of the same
 * slope, where the crimson forest meets a tongue of warped growth: a warped fungus stands on its own patch of nylium, a
 * pit beside the clearing holds a small lava pool, and a fungus that came down lies across the floor with its cap broken
 * open, shroomlights in the wreck at ground height.
 */
public final class CrimsonDresser implements SiteDresser {
    private static final int[][] HOME_FUNGI = {{-12, -12}, {9, 12}, {-2, 13}};
    private static final int[][] GROVE_FUNGI = {{33, -8}, {11, 9}};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        Random random = new Random(seed ^ 0xC1L);
        for (DemoSite.Pad pad : site.pads()) {
            NetherTerrain.fell(shape, pad.rect().grow(DemoSite.WORK_ZONE_GROWTH), pad.y() - 3, pad.y() + pad.clear() + 4);
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            NetherTerrain.fell(shape, band.rect().grow(2), band.y1() - 4, band.y2() + 4);
            NetherTerrain.clearGrowth(shape, band.rect(), band.y1() - 1, band.y2() + 1);
        }
        List<DemoSite.Rect> allKeep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            allKeep.add(pad.rect().grow(2));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            allKeep.add(band.rect().grow(1));
        }
        nature.roughen(new DemoSite.Box(-14, 1, -28, 36, 12, -12), allKeep, 0.55);
        home(shape, site, nature, seed, random);
        grove(shape, site, nature, seed, random);
        NetherTerrain.lightSeams(shape, new DemoSite.Box(-12, 1, -26, 34, 12, -13), padRects(site, 4), 9, 7.0, Material.GLOWSTONE, seed ^ 0x6DL);
        DemoSite.Box canopy = new DemoSite.Box(-14, 3, -28, 36, 16, 16);
        NetherTerrain.lightCaps(shape, canopy, 0.2, seed ^ 0x6EL);
        NetherTerrain.hangGlow(shape, new DemoSite.Box(-14, 6, -28, 36, 24, 16), allKeep, 8, 7.0, seed ^ 0x6CL);
        NetherTerrain.weep(shape, canopy, allKeep, 0.18, seed ^ 0x6FL);
        NetherTerrain.settle(shape, site);
    }

    private static void home(SiteShaping shape, DemoSite site, Nature nature, long seed, Random random) {
        DemoSite.Pad pad = site.homePad();
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.Surface floor = floor(seed);
        NetherTerrain.clearGrowth(shape, core.grow(2), y - 2, y + pad.clear());
        nature.pad(core, y, pad.clear(), 5, NetherTerrain.cover(floor), 0.3, (x, z) -> NetherTerrain.floor(shape, x, z, y + 3, y - 4) <= y + 2);
        List<DemoSite.Rect> keep = keep(core, site.homeViewpoint());
        swell(shape, core, y, keep, floor, seed ^ 0x40L);
        NetherTerrain.mound(shape, -9, 6, 2.4, 2, y + 3, y - 3, floor, keep, seed ^ 0x41L);
        NetherTerrain.mound(shape, 8, -9, 2.0, 1, y + 3, y - 3, floor, keep, seed ^ 0x42L);
        NetherTerrain.mound(shape, 7, 7, 1.8, 1, y + 3, y - 3, floor, keep, seed ^ 0x44L);
        NetherTerrain.hollow(shape, -8, -6, 1.8, y + 2, y - 3, NetherTerrain.NETHERRACK, keep, seed ^ 0x45L);
        for (int[] spot : HOME_FUNGI) {
            NetherTerrain.fungus(shape, spot[0], spot[1], y + 4, y - 4, TreeType.CRIMSON_FUNGUS, random);
        }
        litter(shape, core, keep, y, seed ^ 0x46L);
        undergrowth(shape, core, keep, y, seed ^ 0x43L);
    }

    private static void grove(SiteShaping shape, DemoSite site, Nature nature, long seed, Random random) {
        DemoSite.Viewpoint viewpoint = site.viewpoint("grove");
        DemoSite.Pad pad = NetherWastesDresser.padAt(site, viewpoint);
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.Surface floor = floor(seed ^ 0x2L);
        NetherTerrain.clearGrowth(shape, core.grow(2), y - 2, y + pad.clear());
        nature.pad(core, y, pad.clear(), 5, NetherTerrain.cover(floor), 0.3, (x, z) -> NetherTerrain.floor(shape, x, z, y + 3, y - 4) <= y + 2);
        List<DemoSite.Rect> keep = keep(core, viewpoint);
        swell(shape, core, y, keep, floor, seed ^ 0x50L);

        SiteShaping.Mask pit = SiteShaping.irregular(new DemoSite.Rect(13, 1, 19, 5), 1, 3, seed ^ 0x51L);
        NetherTerrain.pool(shape, pit, y - 2, y - 8, (x, z, depth) -> depth == 0 ? Material.CRIMSON_NYLIUM.createBlockData() : NetherTerrain.NETHERRACK);

        fallen(shape, 24, 4, y + 3, y - 3, seed ^ 0x52L);
        for (int[] spot : GROVE_FUNGI) {
            NetherTerrain.fungus(shape, spot[0], spot[1], y + 4, y - 4, TreeType.CRIMSON_FUNGUS, random);
        }
        BlockData warped = Material.WARPED_NYLIUM.createBlockData();
        NetherTerrain.patch(shape, 33, -18, 3.4, y + 6, y - 3, warped, keep, seed ^ 0x54L);
        NetherTerrain.patch(shape, 35, -12, 2.2, y + 6, y - 3, warped, keep, seed ^ 0x55L);
        List<DemoSite.Rect> bands = new ArrayList<>();
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            bands.add(band.rect().grow(1));
        }
        NetherTerrain.patch(shape, 28, -9, 3.0, y + 6, y - 3, warped, bands, seed ^ 0x59L);
        NetherTerrain.patch(shape, 31, -13, 2.6, y + 6, y - 3, warped, bands, seed ^ 0x5AL);
        NetherTerrain.fungus(shape, 33, -18, y + 6, y - 3, TreeType.WARPED_FUNGUS, random);
        SiteShaping.Mask tongue = SiteShaping.irregular(new DemoSite.Rect(27, -21, 37, -8), 2, 4, seed ^ 0x56L);
        for (DemoSite.Rect rect : keep) {
            tongue = tongue.minus(rect);
        }
        NetherTerrain.flora(shape, tongue, y + 6, y - 3, 0.4, 3.0,
                new Nature.Flora(List.of(Material.WARPED_ROOTS, Material.NETHER_SPROUTS, Material.WARPED_FUNGUS), List.of(5, 3, 1)), seed ^ 0x57L);
        litter(shape, core, keep, y, seed ^ 0x58L);
        undergrowth(shape, core, keep, y, seed ^ 0x53L);
    }

    /** The floor around a clearing rolled twice, so it swells a block or two and dips between the fungi. */
    private static void swell(SiteShaping shape, DemoSite.Rect core, int y, List<DemoSite.Rect> keep, NetherTerrain.Surface floor, long seed) {
        NetherTerrain.roll(shape, core.grow(12), y - 1, keep, floor, 0.7, seed);
        NetherTerrain.roll(shape, core.grow(12), y, keep, floor, 0.5, seed ^ 0x9L);
    }

    /** Netherrack lumps half grown over with nylium lying around the clearing. */
    private static void litter(SiteShaping shape, DemoSite.Rect core, List<DemoSite.Rect> keep, int y, long seed) {
        NetherTerrain.rubble(shape, core.grow(11), 6, 4.5, y + 3, y - 3,
                List.of(NetherTerrain.NETHERRACK, NetherTerrain.NETHERRACK, Material.CRIMSON_NYLIUM.createBlockData()), keep, seed);
    }

    /**
     * A huge fungus lying on the floor: a stem five long running east from (x, z), and at its east end the cap broken into a
     * low heap of wart with two shroomlights in it.
     */
    private static void fallen(SiteShaping shape, int x, int z, int top, int bottom, long seed) {
        Orientable stem = (Orientable) Material.CRIMSON_STEM.createBlockData();
        stem.setAxis(Axis.X);
        for (int dx = 0; dx < 5; dx++) {
            int floor = NetherTerrain.floor(shape, x + dx, z, top, bottom);
            if (floor >= bottom && floor <= top) {
                shape.set(x + dx, floor + 1, z, stem);
            }
        }
        BlockData wart = Material.NETHER_WART_BLOCK.createBlockData();
        Random random = new Random(seed);
        int cx = x + 6;
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                double reach = 2.2 + random.nextDouble() * 0.8;
                if (Math.hypot(dx - 0.5, dz) > reach) {
                    continue;
                }
                int floor = NetherTerrain.floor(shape, cx + dx, z + dz, top, bottom);
                if (floor < bottom || floor > top) {
                    continue;
                }
                int height = Math.abs(dz) <= 1 && dx >= 0 && dx <= 1 ? 2 : 1;
                boolean light = dx == 0 && dz == -1 || dx == 2 && dz == 1;
                for (int dy = 1; dy <= height; dy++) {
                    shape.set(cx + dx, floor + dy, z + dz, light && dy == height ? Material.SHROOMLIGHT.createBlockData() : wart);
                }
            }
        }
    }

    private static void undergrowth(SiteShaping shape, DemoSite.Rect core, List<DemoSite.Rect> keep, int y, long seed) {
        SiteShaping.Mask ground = new SiteShaping.Mask(core.grow(12));
        for (int x = core.x1() - 12; x <= core.x2() + 12; x++) {
            for (int z = core.z1() - 12; z <= core.z2() + 12; z++) {
                ground.put(x, z, !NetherTerrain.inAny(keep, x, z));
            }
        }
        NetherTerrain.flora(shape, ground, y + 4, y - 4, 0.38, 4.0,
                new Nature.Flora(List.of(Material.CRIMSON_ROOTS, Material.CRIMSON_FUNGUS, Material.NETHER_SPROUTS), List.of(7, 2, 1)), seed);
        NetherTerrain.flora(shape, SiteShaping.Mask.of(core), y, y - 1, 0.08, 3.0,
                new Nature.Flora(List.of(Material.CRIMSON_ROOTS, Material.CRIMSON_FUNGUS), List.of(4, 1)), seed ^ 0x3L);
    }

    private static List<DemoSite.Rect> keep(DemoSite.Rect core, DemoSite.Viewpoint viewpoint) {
        List<DemoSite.Rect> keep = new ArrayList<>(List.of(core.grow(1)));
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        return keep;
    }

    private static List<DemoSite.Rect> padRects(DemoSite site, int grow) {
        List<DemoSite.Rect> rects = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            rects.add(pad.rect().grow(grow));
        }
        return rects;
    }

    private static NetherTerrain.Surface floor(long seed) {
        BlockData nylium = Material.CRIMSON_NYLIUM.createBlockData();
        return (x, z, depth) -> {
            if (depth > 0) {
                return NetherTerrain.NETHERRACK;
            }
            return NetherTerrain.organic(seed ^ 0x19L, x, z, 3.0) < 0.3 ? NetherTerrain.NETHERRACK : nylium;
        };
    }
}
