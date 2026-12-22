package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

/**
 * nether-wastes: two places in one wide netherrack cavern. Home is on the cavern floor: only the ground the sets stand on
 * is level, the rest keeps its own swell, rolled again by a block or two, with netherrack mounds, loose stone, gravel and
 * soul sand in the hollows, quartz weathering out of the rises, fires scattered singly over the floor, a lava pool sunk
 * below the floor at the foot of the north cliff and the lava lake to the east. Glowstone grows from the cliff faces near
 * the floor. warped-rise is a clearing on the warped plateau west of the floor, under the tall fungi, looking north up the
 * wooded slope, lit by the shroomlights in the caps around it.
 */
public final class NetherWastesDresser implements SiteDresser {
    private static final int LAKE_SURFACE = -3;
    private static final int NORTH_SURFACE = -2;
    private static final int[][] MOUNDS = {{-11, -13, 35, 2}, {-12, 4, 30, 2}, {11, -17, 30, 2}, {-4, -23, 45, 3}, {16, -24, 30, 2}, {-14, -6, 25, 1},
            {9, 8, 22, 1}, {-7, 9, 20, 1}};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        NetherTerrain.putOutFire(shape, new DemoSite.Box(-56, -6, -44, 30, 30, 22));
        home(shape, site, nature, seed);
        warped(shape, site, nature, seed);
        NetherTerrain.settle(shape, site);
    }

    private static void home(SiteShaping shape, DemoSite site, Nature nature, long seed) {
        DemoSite.Pad pad = site.homePad();
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.Surface rack = (x, z, depth) -> NetherTerrain.NETHERRACK;
        NetherTerrain.clearGrowth(shape, core.grow(10), y - 2, y + pad.clear());
        nature.pad(core, y, pad.clear(), 7, NetherTerrain.cover(rack), 1.0, (x, z) -> true);

        List<DemoSite.Rect> keep = keep(core, site.homeViewpoint());
        NetherTerrain.roll(shape, core.grow(14), y - 1, keep, rack, 0.7, seed ^ 0x40L);
        NetherTerrain.roll(shape, core.grow(14), y, keep, rack, 0.5, seed ^ 0x44L);

        List<DemoSite.Rect> clearOf = new ArrayList<>(keep);
        clearOf.add(new DemoSite.Rect(-7, -19, 7, -13));
        for (int[] mound : MOUNDS) {
            NetherTerrain.mound(shape, mound[0], mound[1], mound[2] / 10.0, mound[3], y + 4, y - 4, rack, clearOf, seed ^ mound[0] * 31L ^ mound[1]);
        }
        BlockData soulSand = Material.SOUL_SAND.createBlockData();
        BlockData gravel = Material.GRAVEL.createBlockData();
        SiteShaping.Mask seep = SiteShaping.irregular(new DemoSite.Rect(-12, -6, -8, -1), 1, 3, seed ^ 0x55L);
        NetherTerrain.carve(shape, seep, y - 3, y + 2);
        NetherTerrain.pool(shape, seep, y - 2, y - 6, rack);
        NetherTerrain.hollow(shape, -12, 2, 1.8, y + 2, y - 3, soulSand, clearOf, seed ^ 0x5EL);
        NetherTerrain.hollow(shape, 8, -10, 1.8, y + 2, y - 3, gravel, clearOf, seed ^ 0x5AL);
        NetherTerrain.patch(shape, 4, -20, 2.2, y + 2, y - 3, soulSand, clearOf, seed ^ 0x56L);

        SiteShaping.Mask east = SiteShaping.irregular(new DemoSite.Rect(14, -22, 40, 16), 3, 7, seed ^ 0x51L);
        NetherTerrain.pool(shape, east, LAKE_SURFACE, -16, rack);
        SiteShaping.Mask west = SiteShaping.irregular(new DemoSite.Rect(-34, -12, -19, 0), 2, 5, seed ^ 0x77L);
        NetherTerrain.pool(shape, west, -4, -16, rack);
        SiteShaping.Mask north = SiteShaping.irregular(new DemoSite.Rect(-6, -32, 11, -26), 2, 4, seed ^ 0x3BL);
        NetherTerrain.carve(shape, north, NORTH_SURFACE - 2, NORTH_SURFACE + 5);
        NetherTerrain.pool(shape, north, NORTH_SURFACE, -10, rack);
        NetherTerrain.patch(shape, 1, -24, 3.0, y + 2, y - 4, gravel, clearOf, seed ^ 0x57L);
        NetherTerrain.patch(shape, 12, -7, 1.8, y + 2, y - 4, gravel, clearOf, seed ^ 0x58L);
        NetherTerrain.patch(shape, -10, 7, 1.6, y + 2, y - 4, Material.MAGMA_BLOCK.createBlockData(), clearOf, seed ^ 0x59L);

        DemoSite.Rect floor = new DemoSite.Rect(-16, -26, 13, 10);
        List<BlockData> stones = List.of(NetherTerrain.NETHERRACK, NetherTerrain.NETHERRACK, NetherTerrain.NETHERRACK,
                Material.MAGMA_BLOCK.createBlockData(), Material.NETHER_QUARTZ_ORE.createBlockData());
        NetherTerrain.rubble(shape, floor, 14, 4.0, y + 3, y - 4, stones, clearOf, seed ^ 0x5BL);
        NetherTerrain.ore(shape, new DemoSite.Box(-18, y - 2, -30, 14, y + 14, 10), keep(core.grow(2), site.homeViewpoint()), 12, 5.0,
                Material.NETHER_QUARTZ_ORE, seed ^ 0x5CL);
        NetherTerrain.ore(shape, new DemoSite.Box(-22, y + 3, -36, 24, y + 18, -20), List.of(), 5, 7.0, Material.NETHER_GOLD_ORE, seed ^ 0x5DL);

        List<DemoSite.Rect> fireKeep = new ArrayList<>(keep);
        fireKeep.add(core.grow(DemoSite.WORK_ZONE_GROWTH + 1));
        NetherTerrain.scatterFires(shape, core.grow(9), 7, 3.5, y + 6, y - 4, fireKeep, seed ^ 0xF5L);
        NetherTerrain.scatterFires(shape, new DemoSite.Rect(-18, -28, 13, 12), 9, 4.5, y + 8, y - 4, fireKeep, seed ^ 0xF1L);
        NetherTerrain.lightSeams(shape, new DemoSite.Box(-24, y + 2, -36, 24, y + 16, 12), List.of(core.grow(2)), 22, 5.0, Material.GLOWSTONE,
                seed ^ 0x6DL);
    }

    private static void warped(SiteShaping shape, DemoSite site, Nature nature, long seed) {
        DemoSite.Viewpoint viewpoint = site.viewpoint("warped-rise");
        DemoSite.Pad pad = padAt(site, viewpoint);
        DemoSite.Rect core = pad.rect();
        int y = pad.y();
        NetherTerrain.fell(shape, core.grow(4), y - 1, y + 4);
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            NetherTerrain.fell(shape, band.rect().grow(1), y - 6, band.y2());
            NetherTerrain.clearGrowth(shape, band.rect(), band.y1() - 1, band.y2() + 1);
        }
        NetherTerrain.clearGrowth(shape, core.grow(6), y - 1, y + 3);
        BlockData nylium = Material.WARPED_NYLIUM.createBlockData();
        NetherTerrain.Surface floor = (x, z, depth) -> depth == 0 && NetherTerrain.organic(seed ^ 0x6AL, x, z, 5.0) > 0.2 ? nylium
                : NetherTerrain.NETHERRACK;
        List<DemoSite.Rect> keep = keep(core, viewpoint);
        List<DemoSite.Rect> bands = keep.subList(1, keep.size());
        nature.pad(core, y, pad.clear(), 6, NetherTerrain.cover(floor), 1.0,
                (x, z) -> !NetherTerrain.inAny(bands, x, z) && NetherTerrain.floor(shape, x, z, y + 3, y - 4) >= y - 3
                        && nature.floor(x, z, y + pad.clear() - 1, y - 14) <= y + 3);

        NetherTerrain.roll(shape, core.grow(9), y - 1, keep, floor, 0.6, seed ^ 0x41L);
        NetherTerrain.roll(shape, core.grow(9), y, keep, floor, 0.45, seed ^ 0x45L);
        NetherTerrain.mound(shape, -38, -19, 2.5, 2, y + 3, y - 3, floor, keep, seed ^ 0x62L);
        NetherTerrain.mound(shape, -26, -22, 2.0, 1, y + 3, y - 3, floor, keep, seed ^ 0x63L);
        NetherTerrain.mound(shape, -37, -9, 1.8, 1, y + 3, y - 3, floor, keep, seed ^ 0x66L);
        NetherTerrain.rubble(shape, core.grow(9), 6, 4.0, y + 3, y - 3, List.of(NetherTerrain.NETHERRACK, NetherTerrain.NETHERRACK,
                Material.NETHER_QUARTZ_ORE.createBlockData()), keep, seed ^ 0x67L);

        SiteShaping.Mask ground = new SiteShaping.Mask(core.grow(12));
        for (int x = core.x1() - 12; x <= core.x2() + 12; x++) {
            for (int z = core.z1() - 12; z <= core.z2() + 12; z++) {
                ground.put(x, z, !NetherTerrain.inAny(keep, x, z));
            }
        }
        NetherTerrain.flora(shape, ground, y + 4, y - 4, 0.36, 4.0, Nature.Flora.forBiome("minecraft:warped_forest"), seed ^ 0x64L);
        NetherTerrain.flora(shape, SiteShaping.Mask.of(core), y, y - 1, 0.07, 3.0,
                new Nature.Flora(List.of(Material.NETHER_SPROUTS, Material.WARPED_ROOTS), List.of(3, 1)), seed ^ 0x65L);
        NetherTerrain.lightCaps(shape, new DemoSite.Box(core.x1() - 16, y + 3, core.z1() - 18, core.x2() + 14, y + 22, core.z2() + 10), 0.12,
                seed ^ 0x68L);
    }

    private static List<DemoSite.Rect> keep(DemoSite.Rect core, DemoSite.Viewpoint viewpoint) {
        List<DemoSite.Rect> keep = new ArrayList<>(List.of(core.grow(1)));
        for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        return keep;
    }

    static DemoSite.Pad padAt(DemoSite site, DemoSite.Viewpoint viewpoint) {
        for (DemoSite.Pad pad : site.pads()) {
            if (pad.y() == viewpoint.at().y() && pad.rect().contains(viewpoint.at().x(), viewpoint.at().z())) {
                return pad;
            }
        }
        throw new IllegalStateException("viewpoint " + viewpoint.id() + " stands on no pad");
    }
}
