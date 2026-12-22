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
 * soul-valley: the soul sand valley at the foot of a netherrack mesa whose face leans out over the valley floor. The mesa
 * is left as it stands. Home is the anchor under the lip of the overhang; valley is out on the open floor west of it,
 * where the walk north runs between basalt pillars toward the tall columns at the valley's head, with small lava pools at
 * its south end. Only the ground the sets stand on is levelled; around it the floor keeps its swell, with soul soil
 * ridges, loose basalt, the arched ribs of fossils weathering out of the sand and soul fire burning in the hollows. The
 * raw floor's one- and two-cell lava pockets near the stage are filled, so the pools that stay have rounded edges.
 */
public final class SoulValleyDresser implements SiteDresser {
    private static final int SEA = -1;
    private static final int[][] PILLARS = {{-15, -21, 14}, {-20, -8, 10}, {-17, -36, 18}, {-4, -41, 16}, {-24, -27, 12}, {-14, 8, 9}};
    private static final int[][] RIDGES = {{-16, -14, 30, 2}, {-2, -17, 25, 1}, {-15, 2, 22, 1}, {-1, -30, 28, 2}, {6, 9, 20, 1}};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        NetherTerrain.Surface soul = soul(seed);
        DemoSite.Pad home = site.homePad();
        DemoSite.Viewpoint valleyView = site.viewpoint("valley");
        DemoSite.Pad valley = NetherWastesDresser.padAt(site, valleyView);
        NetherTerrain.putOutFire(shape, new DemoSite.Box(-42, -8, -62, 28, 30, 26));

        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            keep.add(pad.rect().grow(1));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        DemoSite.Rect area = new DemoSite.Rect(valley.rect().x1() - 12, valley.rect().z1() - 8, home.rect().x2() + 6, home.rect().z2() + 10);
        NetherTerrain.fillPockets(shape, area, home.y() - 1, home.y() - 3, 8, soul);
        for (DemoSite.Pad pad : site.pads()) {
            NetherTerrain.clearGrowth(shape, pad.rect().grow(6), pad.y() - 3, pad.y() + pad.clear());
            nature.pad(pad.rect(), pad.y(), pad.clear(), 6, NetherTerrain.cover(soul), 0.8,
                    (x, z) -> !lavaAt(shape, x, z) && nature.floor(x, z, pad.y() + pad.clear() - 1, pad.y() - 14) <= pad.y() + 4);
        }
        NetherTerrain.roll(shape, area, home.y() - 1, keep, soul, 0.7, seed ^ 0x40L);
        NetherTerrain.roll(shape, area, home.y() - 2, keep, soul, 0.6, seed ^ 0x41L);
        NetherTerrain.roll(shape, area, home.y(), keep, soul, 0.45, seed ^ 0x43L);
        NetherTerrain.Surface soil = (x, z, depth) -> depth == 0 ? Material.SOUL_SOIL.createBlockData() : soul.pick(x, z, depth);
        for (int[] ridge : RIDGES) {
            NetherTerrain.mound(shape, ridge[0], ridge[1], ridge[2] / 10.0, ridge[3], home.y() + 4, home.y() - 5, soil, keep, seed ^ ridge[0] * 31L ^ ridge[1]);
        }
        Random random = new Random(seed ^ 0x42L);
        for (int[] pillar : PILLARS) {
            NetherTerrain.pillar(shape, pillar[0], pillar[1], pillar[2] + random.nextInt(5), home.y() + 8, home.y() - 8, random);
        }
        BlockData basalt = NetherTerrain.basalt();
        NetherTerrain.rubble(shape, area, 10, 4.5, home.y() + 4, home.y() - 5,
                List.of(basalt, basalt, Material.SOUL_SOIL.createBlockData(), Material.BLACKSTONE.createBlockData()), keep, seed ^ 0x44L);
        NetherTerrain.fossil(shape, -17, -17, true, 7, home.y() + 4, home.y() - 5, keep);
        NetherTerrain.fossil(shape, 0, -24, false, 6, home.y() + 4, home.y() - 5, keep);
        NetherTerrain.fossil(shape, -19, 1, true, 5, home.y() + 4, home.y() - 5, keep);

        List<DemoSite.Rect> fireKeep = new ArrayList<>(keep);
        for (DemoSite.Pad pad : site.pads()) {
            fireKeep.add(pad.rect().grow(DemoSite.WORK_ZONE_GROWTH + 1));
        }
        NetherTerrain.scatterFires(shape, new DemoSite.Rect(area.x1() - 4, area.z1() - 6, area.x2() + 2, area.z2() + 4), 26, 3.5, home.y() + 5,
                home.y() - 6, fireKeep, seed ^ 0xF3L);
        NetherTerrain.hangGlow(shape, new DemoSite.Box(-6, 5, -18, 14, 20, 12), keep, 9, 5.0, seed ^ 0x6DL);
        NetherTerrain.settle(shape, site);
    }

    private static boolean lavaAt(SiteShaping shape, int x, int z) {
        return shape.block(x, SEA, z).getType() == Material.LAVA;
    }

    private static NetherTerrain.Surface soul(long seed) {
        return NetherTerrain.noisy(seed, 4.0,
                new BlockData[] {Material.SOUL_SAND.createBlockData(), Material.SOUL_SOIL.createBlockData(), Material.SOUL_SAND.createBlockData(),
                        Material.SOUL_SOIL.createBlockData()},
                new double[] {0.35, 0.52, 0.68}, Material.SOUL_SOIL.createBlockData());
    }
}
