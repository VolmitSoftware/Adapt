package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

/**
 * nether-lava: two places on the south shore of the lava sea. Home is a low point of the beach pushed out into the sea:
 * only the point itself is cut to the lava's level, the beach keeps its own wandering shoreline and rises behind it in a
 * netherrack bank with drifts of basalt and blackstone where the delta meets the wastes, loose boulders and basalt
 * pillars. spit is the warped-nylium sandbar west along the shore, under the overhang of the cliff, with lava on three
 * sides and a frayed edge.
 */
public final class NetherLavaDresser implements SiteDresser {
    private static final int SEA = -1;
    private static final int[][] PILLARS = {{-12, 3, 5}, {-16, 0, 3}, {14, 6, 4}, {-21, 6, 6}};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        NetherTerrain.putOutFire(shape, new DemoSite.Box(-60, -8, -40, 28, 28, 26));
        home(shape, site, nature, seed);
        spit(shape, site, nature, seed);
        NetherTerrain.settle(shape, site);
    }

    private static void home(SiteShaping shape, DemoSite site, Nature nature, long seed) {
        DemoSite.Pad pad = site.homePad();
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.Surface beach = beach(seed);
        NetherTerrain.clearGrowth(shape, core.grow(10), y - 3, y + pad.clear());
        nature.pad(core, y, pad.clear(), 6, NetherTerrain.cover(beach), 0.8, (x, z) -> !lavaAt(shape, x, z));

        fray(shape, core.grow(12), core.grow(DemoSite.WORK_ZONE_GROWTH + 1), beach, seed ^ 0x4BL);
        List<DemoSite.Rect> keep = new ArrayList<>(List.of(new DemoSite.Rect(core.x1(), core.z1(), core.x2(), core.z1() + 3)));
        for (DemoSite.CameraBand band : site.homeViewpoint().cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        NetherTerrain.roll(shape, core.grow(12), y - 1, keep, beach, 0.6, seed ^ 0x40L);
        NetherTerrain.roll(shape, core.grow(12), y, keep, beach, 0.45, seed ^ 0x46L);
        keep.set(0, core.grow(1));
        BlockData basalt = NetherTerrain.basalt();
        BlockData blackstone = Material.BLACKSTONE.createBlockData();
        NetherTerrain.patch(shape, -9, 5, 2.8, y + 5, y - 3, basalt, keep, seed ^ 0x41L);
        NetherTerrain.patch(shape, 8, 10, 3.0, y + 6, y - 3, blackstone, keep, seed ^ 0x42L);
        NetherTerrain.patch(shape, -15, 9, 2.4, y + 6, y - 3, blackstone, keep, seed ^ 0x47L);
        NetherTerrain.patch(shape, -2, 11, 1.8, y + 6, y - 3, Material.SOUL_SAND.createBlockData(), keep, seed ^ 0x43L);
        NetherTerrain.patch(shape, 11, 3, 1.5, y + 6, y - 3, Material.MAGMA_BLOCK.createBlockData(), keep, seed ^ 0x48L);
        NetherTerrain.mound(shape, -9, 9, 2.6, 2, y + 6, y - 2, beach, keep, seed ^ 0x44L);
        NetherTerrain.mound(shape, 7, 12, 2.2, 1, y + 6, y - 2, beach, keep, seed ^ 0x49L);
        NetherTerrain.rubble(shape, new DemoSite.Rect(-18, 2, 14, 13), 9, 4.0, y + 6, y - 3,
                List.of(NetherTerrain.NETHERRACK, basalt, basalt, blackstone, Material.MAGMA_BLOCK.createBlockData()), keep, seed ^ 0x4AL);
        Random random = new Random(seed ^ 0x45L);
        for (int[] pillar : PILLARS) {
            NetherTerrain.pillar(shape, pillar[0], pillar[1], pillar[2] + random.nextInt(3), y + 8, y - 6, random);
        }
        List<DemoSite.Rect> fireKeep = new ArrayList<>(keep);
        fireKeep.add(core.grow(DemoSite.WORK_ZONE_GROWTH + 1));
        NetherTerrain.scatterFires(shape, new DemoSite.Rect(-20, 2, 16, 14), 6, 5.0, y + 8, y - 3, fireKeep, seed ^ 0xF2L);
        NetherTerrain.lightSeams(shape, new DemoSite.Box(-24, y + 2, 4, 20, y + 14, 16), List.of(core.grow(2)), 8, 6.0, Material.GLOWSTONE,
                seed ^ 0x6DL);
    }

    private static void spit(SiteShaping shape, DemoSite site, Nature nature, long seed) {
        DemoSite.Viewpoint viewpoint = site.viewpoint("spit");
        DemoSite.Pad pad = NetherWastesDresser.padAt(site, viewpoint);
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.fell(shape, core.grow(4), y - 1, y + 6);
        NetherTerrain.clearGrowth(shape, core.grow(6), y - 2, y + 4);
        BlockData nylium = Material.WARPED_NYLIUM.createBlockData();
        NetherTerrain.Surface bar = (x, z, depth) -> depth == 0 && NetherTerrain.organic(seed ^ 0x71L, x, z, 2.6) > 0.3 ? nylium
                : NetherTerrain.NETHERRACK;
        nature.pad(core, y, pad.clear(), 4, NetherTerrain.cover(bar), 0.7,
                (x, z) -> !lavaAt(shape, x, z) && NetherTerrain.floor(shape, x, z, y + 3, y - 3) >= y - 2);
        fray(shape, core.grow(7), core.grow(DemoSite.WORK_ZONE_GROWTH + 1), bar, seed ^ 0x74L);

        List<DemoSite.Rect> keep = new ArrayList<>(List.of(core.grow(1)));
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        SiteShaping.Mask ground = new SiteShaping.Mask(core.grow(10));
        for (int x = core.x1() - 10; x <= core.x2() + 10; x++) {
            for (int z = core.z1() - 10; z <= core.z2() + 10; z++) {
                ground.put(x, z, !NetherTerrain.inAny(keep, x, z));
            }
        }
        NetherTerrain.flora(shape, ground, y + 4, y - 2, 0.26, 3.0,
                new Nature.Flora(List.of(Material.WARPED_ROOTS, Material.NETHER_SPROUTS, Material.WARPED_FUNGUS), List.of(5, 4, 1)), seed ^ 0x72L);
        SiteShaping.Mask coreGround = SiteShaping.Mask.of(new DemoSite.Rect(core.x1(), core.z1() + 2, core.x2(), core.z2()));
        NetherTerrain.flora(shape, coreGround, y, y - 1, 0.08, 2.5,
                new Nature.Flora(List.of(Material.NETHER_SPROUTS, Material.WARPED_ROOTS), List.of(3, 1)), seed ^ 0x73L);
        NetherTerrain.lightCaps(shape, new DemoSite.Box(core.x1() - 14, y + 3, core.z1() - 6, core.x2() + 10, y + 24, core.z2() + 14), 0.14,
                seed ^ 0x75L);
    }

    /**
     * Frays a shoreline outside the keep rect, three passes: lava cells at sea level beside the edge become shore where an
     * organic field is high, and shore cells at sea level with lava on two sides melt back into the sea where it is low,
     * so the edge wanders in spurs and bays instead of stepping.
     */
    private static void fray(SiteShaping shape, DemoSite.Rect area, DemoSite.Rect keep, NetherTerrain.Surface bar, long seed) {
        BlockData lava = Material.LAVA.createBlockData();
        for (int pass = 0; pass < 3; pass++) {
            List<int[]> fill = new ArrayList<>();
            List<int[]> melt = new ArrayList<>();
            for (int x = area.x1(); x <= area.x2(); x++) {
                for (int z = area.z1(); z <= area.z2(); z++) {
                    if (keep.contains(x, z)) {
                        continue;
                    }
                    Material type = shape.block(x, SEA, z).getType();
                    int solid = 0;
                    int open = 0;
                    for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        Material near = shape.block(x + side[0], SEA, z + side[1]).getType();
                        solid += NetherTerrain.floorBlock(shape.block(x + side[0], SEA, z + side[1])) ? 1 : 0;
                        open += near == Material.LAVA ? 1 : 0;
                    }
                    double field = NetherTerrain.organic(seed + pass, x, z, 1.8);
                    if (type == Material.LAVA && solid >= 1 && field > 0.6 - solid * 0.07) {
                        fill.add(new int[] {x, z});
                    } else if (NetherTerrain.floorBlock(shape.block(x, SEA, z)) && open >= 2 && field < 0.22 + open * 0.06
                            && shape.block(x, SEA + 1, z).getType().isAir()) {
                        melt.add(new int[] {x, z});
                    }
                }
            }
            for (int[] cell : fill) {
                shape.set(cell[0], SEA, cell[1], bar.pick(cell[0], cell[1], 0));
                shape.set(cell[0], SEA - 1, cell[1], NetherTerrain.NETHERRACK);
            }
            for (int[] cell : melt) {
                shape.set(cell[0], SEA, cell[1], lava);
            }
        }
    }

    /** True where the raw sea reaches the column: lava at sea level. */
    private static boolean lavaAt(SiteShaping shape, int x, int z) {
        return shape.block(x, SEA, z).getType() == Material.LAVA;
    }

    /** Netherrack with the delta's basalt and blackstone drifting through it in ragged blobs. */
    private static NetherTerrain.Surface beach(long seed) {
        BlockData basalt = NetherTerrain.basalt();
        BlockData blackstone = Material.BLACKSTONE.createBlockData();
        return (x, z, depth) -> {
            if (depth > 0) {
                return NetherTerrain.NETHERRACK;
            }
            double drift = NetherTerrain.organic(seed ^ 0x5CL, x, z, 3.4);
            if (drift > 0.74) {
                return basalt;
            }
            if (drift < 0.2) {
                return blackstone;
            }
            return NetherTerrain.NETHERRACK;
        };
    }
}
