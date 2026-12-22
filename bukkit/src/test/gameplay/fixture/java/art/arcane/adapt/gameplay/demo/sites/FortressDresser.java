package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

/**
 * fortress: two places on the roofs of a generated fortress, whose corridor blocks stand on brick walls that drop forty
 * blocks to the lava sea. Home is the roof the netherrack has grown over: the hill slopes down onto it from the west and
 * north and the cavern roof hangs over it. Glowstone hangs from that roof, rubble from the hill has spilled onto the
 * bricks at its foot and fires burn on the hill's shoulders. cross is the far end of the corridor block that crosses south
 * of it, looking north across the drop at home's brick walls and the hill. A player has crossed here before and left a
 * few torches along the way. Only loose stone is touched; fortress blocks stay as generated apart from a few cracked
 * bricks.
 */
public final class FortressDresser implements SiteDresser {
    private static final int[][] FIRES = {{-9, -4}, {-6, -12}, {-12, 2}, {-3, -10}};
    private static final int[][] RUBBLE = {{-5, -3, 22, 1}, {-2, -9, 20, 1}, {-6, 3, 16, 1}};
    private static final int[][] TORCHES = {{-1, -9}, {-6, 4}, {-9, 8}, {-10, 17}, {9, 18}, {2, 18}};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        BlockData bricks = Material.NETHER_BRICKS.createBlockData();
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            keep.add(pad.rect().grow(1));
            nature.pad(pad.rect(), pad.y(), pad.clear(), 0, NetherTerrain.cover((x, z, depth) -> bricks), 0.0, (x, z) -> false);
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        DemoSite.Pad home = site.homePad();
        int y = home.y();
        NetherTerrain.Surface rubble = (x, z, depth) -> NetherTerrain.NETHERRACK;
        for (int[] heap : RUBBLE) {
            NetherTerrain.mound(shape, heap[0], heap[1], heap[2] / 10.0, heap[3], y + 2, y - 2, rubble, keep, seed ^ heap[0] * 31L ^ heap[1]);
        }
        NetherTerrain.rubble(shape, new DemoSite.Rect(-12, -12, 4, 6), 5, 3.5, y + 2, y - 2,
                List.of(NetherTerrain.NETHERRACK, NetherTerrain.NETHERRACK, Material.NETHER_QUARTZ_ORE.createBlockData()), keep, seed ^ 0x36L);
        NetherTerrain.patch(shape, -10, -8, 2.4, y + 8, y - 1, Material.SOUL_SAND.createBlockData(), keep, seed ^ 0x32L);
        NetherTerrain.patch(shape, -14, -2, 2.0, y + 8, y - 1, Material.MAGMA_BLOCK.createBlockData(), keep, seed ^ 0x33L);
        crack(shape, new DemoSite.Rect(-11, -16, 14, 24), y - 1, keep, seed ^ 0x35L);
        NetherTerrain.putOutFire(shape, new DemoSite.Box(-30, -4, -30, 20, 24, 34));
        for (int[] spot : FIRES) {
            NetherTerrain.fire(shape, spot[0], spot[1], y + 10, y);
        }
        NetherTerrain.scatterFires(shape, new DemoSite.Rect(-24, -24, -4, 2), 7, 4.0, y + 12, y, keep, seed ^ 0xF4L);
        NetherTerrain.hangGlow(shape, new DemoSite.Box(-12, 8, -14, 10, 14, 6), List.of(), 6, 5.0, seed ^ 0x6DL);
        NetherTerrain.lightSeams(shape, new DemoSite.Box(-26, y + 1, -26, -6, y + 12, 6), keep, 8, 6.0, Material.GLOWSTONE, seed ^ 0x6EL);
        for (int[] spot : TORCHES) {
            NetherTerrain.torch(shape, spot[0], spot[1], y + 1, y - 1);
        }
        NetherTerrain.settle(shape, site);
    }

    /** Swaps a scattering of the fortress's roof bricks for cracked ones, away from the pads. */
    private static void crack(SiteShaping shape, DemoSite.Rect area, int y, List<DemoSite.Rect> keep, long seed) {
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                Block block = shape.block(x, y, z);
                if (block.getType() != Material.NETHER_BRICKS || NetherTerrain.inAny(keep, x, z)) {
                    continue;
                }
                if (NetherTerrain.organic(seed, x, z, 1.6) > 0.72) {
                    block.setBlockData(Material.CRACKED_NETHER_BRICKS.createBlockData(), false);
                }
            }
        }
    }
}
