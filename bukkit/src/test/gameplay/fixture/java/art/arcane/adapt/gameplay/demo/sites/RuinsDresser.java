package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

/**
 * The approach to village D, two places. Home is the knoll under the mountain's east cliff, where the trail to the
 * village starts; the knoll keeps its own slope, carries the broken walls of an old watch house on its crest, and only
 * the start is levelled. Lakeside is the meadow below the knoll between the inlet and the lake, with the ruined portal
 * half buried in it. Every slope's contours are warped so no lip runs straight. A worn trail runs from home toward the
 * village and a fainter one down to the lakeside; trees stand at the cliff foot, meadow grass and flowers grow in
 * drifts, reeds along the inlet.
 */
public final class RuinsDresser implements SiteDresser {
    private static final int REACH = 7;
    private static final double RELIEF = 0.6;
    private static final List<SiteShaping.Point> TRAIL = List.of(new SiteShaping.Point(0, -3), new SiteShaping.Point(-3, -13),
            new SiteShaping.Point(-6, -24), new SiteShaping.Point(-9, -34), new SiteShaping.Point(-13, -46));
    private static final List<SiteShaping.Point> TO_LAKE = List.of(new SiteShaping.Point(2, 2), new SiteShaping.Point(7, -1),
            new SiteShaping.Point(11, -5), new SiteShaping.Point(13, -8));
    private static final DemoSite.Rect KNOLL = new DemoSite.Rect(-16, -30, 8, 20);
    private static final DemoSite.Rect MEADOW = new DemoSite.Rect(-24, -42, 40, 24);
    private static final DemoSite.Rect WARP_AREA = new DemoSite.Rect(-30, -44, 40, 24);
    /** The crest of the knoll west of home, where an old watch house has fallen to two broken walls. */
    private static final DemoSite.Rect RUIN = new DemoSite.Rect(-10, -8, -5, -1);
    private static final DemoSite.Rect CLIFF_FOOT = new DemoSite.Rect(-17, -3, -10, 14);
    /** Trees standing along the trail north, framing the view up it toward the village. */
    private static final DemoSite.Rect TRAIL_GROVE = new DemoSite.Rect(-16, -34, 4, -14);
    /** Meadow trees beyond the half-buried portal, between it and the far lake shore. */
    private static final DemoSite.Rect NORTH_MEADOW = new DemoSite.Rect(4, -42, 22, -30);
    private static final Material[] WALL = {Material.MOSSY_STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.STONE_BRICKS,
            Material.CRACKED_STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.MOSSY_COBBLESTONE, Material.COBBLESTONE, Material.ANDESITE};

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        BuildingKit kit = new BuildingKit(shape);
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            WaterTerrain.fell(shape, pad.rect().grow(REACH), pad.y() - 3, pad.y() + pad.clear());
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 3, pad.y() + pad.clear(), true);
            // the floodplain pad never raises the lower meadow around it: that keeps the hollow its low cameras look over
            boolean floodplain = pad.y() < 0;
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF,
                    (x, z) -> shape.surface(x, z) == shape.ground(x, z) && !(floodplain && shape.ground(x, z) < pad.y() - 1));
            WaterTerrain.buryGrass(shape, pad.rect().grow(REACH + 1), pad.y() - 10, pad.y() + 2);
        }
        List<DemoSite.Rect> keepOut = new ArrayList<>(cores);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keepOut.add(band.rect());
            WaterTerrain.fell(shape, band.rect().grow(1), band.y1(), band.y2() + 2);
            WaterTerrain.clearTallPlants(shape, band.rect(), band.y1() - 1, band.y2());
        }
        SiteShaping.Mask slopes = SiteShaping.Mask.of(WARP_AREA);
        for (DemoSite.Rect rect : keepOut) {
            slopes.minus(rect.grow(2));
        }
        WaterTerrain.warp(shape, slopes, 3.0, 6.0, 1, shape.seed() ^ 0x5A0EL);
        DemoSite.Pad floodplain = site.pads().get(1);
        SiteShaping.Mask lip = SiteShaping.Mask.of(floodplain.rect().grow(REACH + 2)).minus(floodplain.rect().grow(1));
        for (DemoSite.CameraBand band : site.cameraBands()) {
            lip.minus(band.rect().grow(1));
        }
        WaterTerrain.warp(shape, lip, 2.5, 4.0, 1, shape.seed() ^ 0x11F0L);
        ruin(shape);
        nature.path(TRAIL, 1.0, 2.0, 5.0);
        nature.path(TO_LAKE, 0.6, 1.2, 3.0);
        DemoSite.Viewpoint lakeside = site.viewpoint("lakeside");
        int lx = lakeside.at().x();
        int lz = lakeside.at().z();
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), lx + 10, lz + 8, BlockFace.WEST);
        log(shape, lx - 9, lz - 14);
        reeds(shape, MEADOW, keepOut);
        SiteShaping.Mask open = grass(shape, MEADOW, keepOut);
        nature.flora(open, 0.34, 5.0, null);
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.OXEYE_DAISY), List.of(20, 1, 1));
        for (DemoSite.Rect core : cores) {
            nature.flora(SiteShaping.Mask.of(core), 0.18, 4.0, tufts);
        }
        nature.trees(grass(shape, KNOLL, keepOut).minus(RUIN.grow(2)), 5, 6.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        SiteShaping.Mask foot = grass(shape, CLIFF_FOOT, keepOut).minus(RUIN.grow(1));
        nature.trees(foot, 4, 4.0, List.of(Nature.Species.OAK, Nature.Species.SPRUCE, Nature.Species.BIRCH));
        nature.trees(grass(shape, TRAIL_GROVE, keepOut), 5, 5.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        nature.trees(grass(shape, NORTH_MEADOW, keepOut), 5, 5.0, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        WaterTerrain.dropOrphanLeaves(shape, site.ringBounds());
        WaterTerrain.settleRing(shape, site);
    }

    /**
     * The fallen watch house on the knoll: an L of wall along the west and north edges of {@link #RUIN}, footed a block
     * into the ground, its height wandering from a stump to four courses with a corner that stands tallest, a doorway
     * gap, mixed weathered stone with moss on the broken tops and vines down the inner faces, and the stones that came
     * down lying half sunk in the turf around it.
     */
    private static void ruin(SiteShaping shape) {
        long seed = shape.seed() ^ 0x2C1BL;
        List<SiteShaping.Point> wall = new ArrayList<>();
        for (int z = RUIN.z2(); z >= RUIN.z1(); z--) {
            wall.add(new SiteShaping.Point(RUIN.x1(), z));
        }
        for (int x = RUIN.x1() + 1; x <= RUIN.x2(); x++) {
            wall.add(new SiteShaping.Point(x, RUIN.z1()));
        }
        for (int index = 0; index < wall.size(); index++) {
            SiteShaping.Point cell = wall.get(index);
            int x = cell.x();
            int z = cell.z();
            boolean corner = x == RUIN.x1() && z == RUIN.z1();
            boolean door = x == RUIN.x1() && (z == RUIN.z1() + 3 || z == RUIN.z1() + 4);
            double fade = Math.min(index, wall.size() - 1 - index) / 3.0;
            int height = corner ? 5 : door ? 0 : (int) Math.round(Math.min(fade, 1.0) * (1 + SiteShaping.noise(seed, index / 2.5, 0.4) * 3.2));
            int ground = shape.ground(x, z);
            shape.set(x, ground, z, WALL[(int) (NaturalPlan.hash(seed ^ 0x1L, x, z) * WALL.length)]);
            WaterTerrain.clearTallPlants(shape, new DemoSite.Rect(x, z, x, z), ground + 1, ground + 6);
            for (int dy = 1; dy <= height; dy++) {
                shape.set(x, ground + dy, z, WALL[(int) (NaturalPlan.hash(seed ^ (dy * 31L), x, z) * WALL.length)]);
            }
            if (height > 0 && NaturalPlan.hash(seed ^ 0x2L, x, z) < 0.4) {
                shape.set(x, ground + height + 1, z, Material.MOSS_CARPET);
            }
            for (int dy = 2; dy <= height; dy++) {
                // vines hang on the inner faces, the side the weather does not scour
                int vx = x == RUIN.x1() ? x + 1 : x;
                int vz = x == RUIN.x1() ? z : z + 1;
                String face = x == RUIN.x1() ? "west" : "north";
                if (shape.block(vx, ground + dy, vz).getType().isAir() && NaturalPlan.hash(seed ^ (dy * 7L), vx, vz) < 0.3) {
                    shape.set(vx, ground + dy, vz, Material.VINE.createBlockData("[" + face + "=true]"));
                }
            }
        }
        DemoSite.Rect spill = RUIN.grow(3);
        for (int x = spill.x1(); x <= spill.x2(); x++) {
            for (int z = spill.z1(); z <= spill.z2(); z++) {
                double roll = NaturalPlan.hash(seed ^ 0x3L, x, z);
                boolean onWall = x == RUIN.x1() && z >= RUIN.z1() && z <= RUIN.z2() || z == RUIN.z1() && x >= RUIN.x1() && x <= RUIN.x2();
                double near = NaturalPlan.coreDistance(new DemoSite.Rect(RUIN.x1(), RUIN.z1(), RUIN.x1() + 1, RUIN.z2()), x, z);
                if (onWall || roll > 0.16 - near * 0.03) {
                    continue;
                }
                int ground = shape.ground(x, z);
                if (shape.surface(x, z) > ground || shape.block(x, ground, z).getType() != Material.GRASS_BLOCK) {
                    continue;
                }
                Material stone = WALL[(int) (NaturalPlan.hash(seed ^ 0x4L, x, z) * WALL.length)];
                Material above = shape.block(x, ground + 1, z).getType();
                if (roll < 0.05 && (above.isAir() || SiteShaping.vegetation(above))) {
                    shape.set(x, ground + 1, z, roll < 0.025 ? stone : Material.COBBLESTONE_SLAB);
                } else {
                    shape.set(x, ground, z, stone);
                }
            }
        }
    }

    /** An old trunk lying in the meadow grass, half mossed over. */
    private static void log(SiteShaping shape, int x, int z) {
        for (int dx = 0; dx < 5; dx++) {
            int ground = shape.ground(x + dx, z);
            Block cell = shape.block(x + dx, ground + 1, z);
            if (cell.isLiquid() || !cell.getType().isAir() && !SiteShaping.vegetation(cell.getType())) {
                return;
            }
            cell.setBlockData(Material.BIRCH_LOG.createBlockData("[axis=x]"), false);
            if (NaturalPlan.hash(shape.seed(), x + dx, z) < 0.45) {
                shape.set(x + dx, ground + 2, z, Material.MOSS_CARPET);
            }
        }
    }

    /** Sugar cane in clumps on dry cells touching the inlet and lake, out of the pads and bands. */
    private static void reeds(SiteShaping shape, DemoSite.Rect area, List<DemoSite.Rect> keepOut) {
        SiteShaping.Mask mask = SiteShaping.Mask.of(area);
        for (DemoSite.Rect rect : keepOut) {
            mask.minus(rect.grow(1));
        }
        int planted = 0;
        for (SiteShaping.Point point : NaturalPlan.drift(mask, 0.3, 3.0, shape.seed() ^ 0xCA4EL)) {
            int x = point.x();
            int z = point.z();
            int ground = shape.ground(x, z);
            if (shape.surface(x, z) > ground || !shape.block(x, ground + 1, z).getType().isAir() && !SiteShaping.vegetation(shape.block(x, ground + 1, z).getType())) {
                continue;
            }
            boolean waterSide = false;
            for (BlockFace face : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                waterSide |= shape.block(x + face.getModX(), ground, z + face.getModZ()).getType() == Material.WATER;
            }
            Material soil = shape.block(x, ground, z).getType();
            if (!waterSide || soil != Material.GRASS_BLOCK && soil != Material.DIRT && soil != Material.SAND) {
                continue;
            }
            int height = 1 + (int) (NaturalPlan.hash(shape.seed(), x, z) * 3);
            for (int dy = 1; dy <= height; dy++) {
                shape.set(x, ground + dy, z, Material.SUGAR_CANE);
            }
            if (++planted >= 18) {
                return;
            }
        }
    }

    /** Grass columns of the rect with air above, outside the keep-out rects grown by 2. */
    private static SiteShaping.Mask grass(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut) {
        SiteShaping.Mask mask = new SiteShaping.Mask(rect);
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                int ground = shape.ground(x, z);
                mask.put(x, z, shape.block(x, ground, z).getType() == Material.GRASS_BLOCK && shape.block(x, ground + 1, z).getType().isAir());
            }
        }
        for (DemoSite.Rect keep : keepOut) {
            mask.minus(keep.grow(2));
        }
        return mask;
    }
}
