package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.SeaPickle;

/**
 * The lakeshore, two places on one shore. Home is a plank jetty off the grassy bank with a fishing hut beside the path
 * that comes down to it; west-cove is the sandy bend of the west bank, a beach with a campfire, boulders and reeds under
 * a wooded rise. In front of each start the lake bed is graded into a swimming lane: firm sand at the start, then the
 * natural bed, every column eased by noise so no shelf runs straight, with seagrass and kelp in drifts on the slopes and
 * a few sea pickles that light the water at night.
 */
public final class ShoreDresser implements SiteDresser {
    /** Columns past a lane its bed still feels the grading. */
    private static final int BASIN_REACH = 9;
    /** How far north of the start the lane floor stays firm at the pad height; beyond it the natural bed takes over. */
    private static final int FIRM_NORTH = 15;
    private static final int[] PILES_X = {-4, 4};
    private static final Material PLANKS = Material.SPRUCE_PLANKS;
    private static final Material PILE = Material.SPRUCE_FENCE;
    private static final List<SiteShaping.Point> HOME_PATH = List.of(new SiteShaping.Point(1, 3), new SiteShaping.Point(2, 8),
            new SiteShaping.Point(-1, 14), new SiteShaping.Point(-6, 22));
    private static final DemoSite.Rect HUT_LOT = new DemoSite.Rect(5, 4, 12, 11);
    private static final List<SiteShaping.Point> BEACH_PATH = List.of(new SiteShaping.Point(-25, -21), new SiteShaping.Point(-29, -16),
            new SiteShaping.Point(-31, -8), new SiteShaping.Point(-28, 2));
    /** A sand spit east of the jetty, washed down into the shallows so the pool and dig cameras stand over water. */
    private static final DemoSite.Rect SPIT = new DemoSite.Rect(4, -3, 12, 0);
    private static final DemoSite.Rect WEST_RISE = new DemoSite.Rect(-40, -40, -30, -6);
    /** The rising bank east of the hut, wooded so the cameras out on the water look back at trees, not sky. */
    private static final DemoSite.Rect EAST_BANK = new DemoSite.Rect(6, 2, 18, 14);
    /** The reed islet a swimmer leaving the jetty heads for, off the lane's east side and out of every band. */
    private static final int ISLET_X = 9;
    private static final int ISLET_Z = -16;

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        BuildingKit kit = new BuildingKit(shape);
        DemoSite.Pad deck = site.homePad();
        List<DemoSite.Rect> lanes = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            if (pad.water()) {
                lanes.add(pad.rect());
            }
        }
        List<SiteShaping.Point> starts = new ArrayList<>();
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            starts.add(new SiteShaping.Point(viewpoint.at().x(), viewpoint.at().z() - 2));
        }
        int waterTop = 2;
        for (DemoSite.Rect lane : lanes) {
            SiteShaping.Point start = nearest(starts, lane);
            // the jetty lane keeps a wading floor one below the pad; the open west cove lies a block deeper
            boolean jettyLane = NaturalPlan.coreDistance(lane, 0, deck.rect().z1()) <= 2;
            int bed = jettyLane ? -1 : -2;
            cove(shape, lane, start, deck.rect(), bed, waterTop, !jettyLane);
            if (jettyLane) {
                underDeck(shape, deck.rect(), bed, waterTop);
            } else {
                beach(shape, lane.grow(BASIN_REACH + 2), waterTop);
            }
        }
        islet(shape, ISLET_X, ISLET_Z, waterTop);
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                cameraWater(shape, viewpoint, band, waterTop);
            }
        }
        underwater(shape, lanes, starts, deck.rect(), waterTop);
        jetty(shape, deck.rect(), deck.y() - 1);
        List<DemoSite.Rect> keepOut = new ArrayList<>();
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keepOut.add(band.rect());
            WaterTerrain.fell(shape, band.rect().grow(1), band.y1(), band.y2() + 2);
            WaterTerrain.clearTallPlants(shape, band.rect(), band.y1() - 1, band.y2());
        }
        SiteShaping.Mask slopes = inland(shape, new DemoSite.Rect(-40, -40, 16, 24), 3);
        for (DemoSite.Rect rect : keepOut) {
            slopes.minus(rect.grow(2));
        }
        slopes.minus(deck.rect().grow(4)).minus(HUT_LOT.grow(2));
        WaterTerrain.warp(shape, slopes, 3.0, 6.0, 1, shape.seed() ^ 0x5A0EL);
        home(shape, nature, kit, site.homeViewpoint());
        westCove(shape, nature, kit, site.viewpoint("west-cove"));
        regrow(shape, nature, keepOut);
        WaterTerrain.keepWater(shape, site.workZones());
        WaterTerrain.dropOrphanLeaves(shape, site.ringBounds());
        WaterTerrain.settleRing(shape, site);
    }

    /**
     * Where a band puts its camera for a start at water level (the viewpoint itself and the submerged set start two
     * columns north of it; eye 1.62 over the start, 6 columns toward the band) the bed is eased down so the eye has
     * open water around and under it: a soft hollow whose floor is three columns wide and whose sides fall a block every
     * second column, the cut faces sediment like the rest of the bed.
     */
    private static void cameraWater(SiteShaping shape, DemoSite.Viewpoint viewpoint, DemoSite.CameraBand band, int waterTop) {
        int floor = (int) Math.floor(viewpoint.at().y() + 1.62) - 3;
        long seed = shape.seed() ^ 0xCA3EL;
        double bx = (band.rect().x1() + band.rect().x2() + 1) / 2.0;
        double bz = (band.rect().z1() + band.rect().z2() + 1) / 2.0;
        for (double startZ : new double[] {0.5, -1.5}) {
            double sx = viewpoint.at().x() + 0.5;
            double sz = viewpoint.at().z() + startZ;
            double length = Math.hypot(bx - sx, bz - sz);
            double cx = sx + (bx - sx) / length * 6.0;
            double cz = sz + (bz - sz) / length * 6.0;
            for (int x = (int) Math.floor(cx) - 6; x <= (int) Math.floor(cx) + 6; x++) {
                for (int z = (int) Math.floor(cz) - 6; z <= (int) Math.floor(cz) + 6; z++) {
                    double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                    int natural = shape.ground(x, z);
                    int target = floor + (int) Math.max(0, Math.floor((d - 1.5) / 2.0 + NaturalPlan.hash(seed, x, z) * 0.5));
                    if (target >= natural || shape.surface(x, z) <= natural && natural > waterTop) {
                        continue;
                    }
                    for (int y = natural; y > target; y--) {
                        shape.set(x, y, z, y <= waterTop ? Material.WATER.createBlockData() : Material.AIR.createBlockData());
                    }
                    shape.set(x, target, z, bedMaterial(seed, x, z));
                    if (shape.block(x, target - 1, z).getType().isAir()) {
                        shape.set(x, target - 1, z, riser(seed, x, target - 1, z));
                    }
                }
            }
        }
    }

    /** Dry columns of the rect with no water within {@code margin} columns, the land a warp may bend. */
    private static SiteShaping.Mask inland(SiteShaping shape, DemoSite.Rect rect, int margin) {
        SiteShaping.Mask mask = new SiteShaping.Mask(rect);
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                boolean dry = true;
                for (int dx = -margin; dx <= margin && dry; dx++) {
                    for (int dz = -margin; dz <= margin && dry; dz++) {
                        dry = shape.surface(x + dx, z + dz) == shape.ground(x + dx, z + dz);
                    }
                }
                mask.put(x, z, dry);
            }
        }
        return mask;
    }

    /**
     * A reed islet out in the lake, the thing a swimmer heads for: a lobed mound of sand and gravel rising off the bed
     * with stones on its flanks, its crown just clear of the water with sugar cane and grass, lily pads on the calm side,
     * sea pickles and seagrass around its foot.
     */
    private static void islet(SiteShaping shape, int cx, int cz, int waterTop) {
        long seed = shape.seed() ^ 0x1515L;
        int reach = 7;
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                double angle = Math.atan2(z - cz, x - cx);
                double lobe = 3.3 + 1.0 * Math.sin(angle * 2 - 1.57) + 0.6 * SiteShaping.noise(seed, x / 2.0 + 0.3, z / 2.0 + 0.9);
                double d = Math.hypot(x - cx, z - cz) / lobe;
                int natural = shape.ground(x, z);
                if (d > 1.9 || shape.surface(x, z) <= natural) {
                    continue;
                }
                int top = d < 0.75 ? waterTop : (int) Math.round(waterTop - 1 - (d - 0.75) * 3.2 + NaturalPlan.hash(seed, x, z) - 0.5);
                if (top <= natural) {
                    continue;
                }
                for (int y = natural + 1; y <= top; y++) {
                    shape.set(x, y, z, y == top ? (d < 0.75 ? crown(seed, x, z) : bedMaterial(seed, x, z)) : riser(seed, x, y, z));
                }
                if (d >= 0.75 && d < 1.3 && NaturalPlan.hash(seed ^ 0x5L, x, z) < 0.3) {
                    shape.set(x, top, z, NaturalPlan.hash(seed ^ 0x6L, x, z) < 0.5 ? Material.MOSSY_COBBLESTONE : Material.ANDESITE);
                }
            }
        }
        for (int x = cx - reach - 2; x <= cx + reach + 2; x++) {
            for (int z = cz - reach - 2; z <= cz + reach + 2; z++) {
                int ground = shape.ground(x, z);
                Material soil = shape.block(x, ground, z).getType();
                double roll = NaturalPlan.hash(seed ^ 0x7L, x, z);
                if (ground == waterTop && shape.block(x, ground + 1, z).getType().isAir()) {
                    boolean edge = false;
                    for (BlockFace face : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                        edge |= shape.block(x + face.getModX(), ground, z + face.getModZ()).getType() == Material.WATER;
                    }
                    if (edge && roll < 0.55 && (soil == Material.SAND || soil == Material.GRASS_BLOCK)) {
                        int height = 1 + (int) (NaturalPlan.hash(seed ^ 0x8L, x, z) * 3);
                        for (int dy = 1; dy <= height; dy++) {
                            shape.set(x, ground + dy, z, Material.SUGAR_CANE);
                        }
                    } else if (soil == Material.GRASS_BLOCK && roll < 0.8) {
                        shape.set(x, ground + 1, z, roll < 0.7 ? Material.SHORT_GRASS : Material.FERN);
                    }
                } else if (shape.block(x, waterTop, z).getType() == Material.WATER && shape.block(x, waterTop + 1, z).getType().isAir()) {
                    double d = Math.hypot(x - cx, z - cz);
                    // lily pads drift on the south-west lee, away from the swimming lane's line
                    if (d > 2.5 && d < 6.5 && x < cx + 1 && roll < 0.22) {
                        shape.set(x, waterTop + 1, z, Material.LILY_PAD);
                    } else if (d < 6 && ground < waterTop - 1 && roll > 0.86) {
                        pickle(shape, x, z, 2 + (int) (roll * 10) % 3);
                    }
                }
            }
        }
    }

    private static Material crown(long seed, int x, int z) {
        double roll = NaturalPlan.hash(seed ^ 0x9L, x, z);
        return roll < 0.55 ? Material.GRASS_BLOCK : roll < 0.85 ? Material.SAND : Material.GRAVEL;
    }

    /** A drowned trunk lying on the bed, one end bedded in the sediment, weed growing beside it. */
    private static void sunkenLog(SiteShaping shape, int x, int z, int length, boolean alongX) {
        for (int step = 0; step < length; step++) {
            int cx = alongX ? x + step : x;
            int cz = alongX ? z : z + step;
            int ground = shape.ground(cx, cz);
            Block cell = shape.block(cx, ground + (step == 0 ? 0 : 1), cz);
            if (step > 0 && !cell.isLiquid() && !SiteShaping.vegetation(cell.getType())) {
                return;
            }
            Orientable trunk = (Orientable) Material.OAK_LOG.createBlockData();
            trunk.setAxis(alongX ? Axis.X : Axis.Z);
            cell.setBlockData(trunk, false);
            if (NaturalPlan.hash(shape.seed() ^ 0x10CL, cx, cz) < 0.4) {
                int side = alongX ? cz + 1 : cz;
                int sideX = alongX ? cx : cx + 1;
                int sideGround = shape.ground(sideX, side);
                if (shape.block(sideX, sideGround + 1, side).getType() == Material.WATER && shape.block(sideX, sideGround + 2, side).isLiquid()) {
                    shape.set(sideX, sideGround + 1, side, Material.SEAGRASS);
                }
            }
        }
    }

    private static SiteShaping.Point nearest(List<SiteShaping.Point> starts, DemoSite.Rect lane) {
        SiteShaping.Point best = starts.getFirst();
        double distance = Double.MAX_VALUE;
        for (SiteShaping.Point start : starts) {
            double d = NaturalPlan.coreDistance(lane, start.x(), start.z());
            if (d < distance) {
                distance = d;
                best = start;
            }
        }
        return best;
    }

    private static double smooth(double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        return clamped * clamped * (3 - 2 * clamped);
    }

    /**
     * Grades the lake bed around one lane. The lane floor is firm sand at {@code bed} from the start to FIRM_NORTH
     * columns out; around that firm stretch the bed eases back to its natural height over a reach that wanders with
     * noise, with low humps on the slope, so the falloff is a soft sandbar and never a row of steps. Beyond the firm
     * stretch the lane is only cut where the natural bed stands above {@code bed}. The water under the jetty deck counts
     * as lane. With {@code slopeBanks} the dry bank inside the reach is cut down into a sand beach along the same
     * falloff instead of standing as a dirt wall over the deepened water; otherwise dry land is never touched. Every
     * cut column gets sand two blocks under its new top, so the faces a step exposes are lake sediment, not dirt.
     */
    private static void cove(SiteShaping shape, DemoSite.Rect lane, SiteShaping.Point start, DemoSite.Rect deck, int bed, int waterTop,
            boolean slopeBanks) {
        long seed = shape.seed() ^ lane.hashCode();
        DemoSite.Rect firm = new DemoSite.Rect(lane.x1(), Math.max(lane.z1(), start.z() - FIRM_NORTH), lane.x2(), lane.z2());
        DemoSite.Rect basin = lane.grow(BASIN_REACH);
        BlockData water = Material.WATER.createBlockData();
        for (int x = basin.x1(); x <= basin.x2(); x++) {
            for (int z = basin.z1(); z <= basin.z2(); z++) {
                int natural = shape.ground(x, z);
                boolean wet = shape.surface(x, z) > natural || SPIT.contains(x, z);
                boolean inLane = lane.contains(x, z) || deck.contains(x, z);
                if (!wet && !inLane && !slopeBanks) {
                    continue;
                }
                double wander = SiteShaping.noise(seed ^ 0x11L, x / 5.0 + 0.3, z / 5.0 + 0.7) * 2.4;
                double reach = 3.0 + 4.0 * SiteShaping.noise(seed ^ 0x12L, x / 7.0 + 0.1, z / 7.0 + 0.4);
                double t = smooth((NaturalPlan.coreDistance(firm, x, z) - wander) / reach);
                double hump = (SiteShaping.noise(seed ^ 0x13L, x / 4.0 + 0.6, z / 4.0 + 0.2) - 0.5) * 8.0 * t * (1 - t);
                // a short ripple on the slope breaks every contour into ragged lips of uneven height
                double ripple = (SiteShaping.noise(seed ^ 0x14L, x / 2.2 + 0.5, z / 2.2 + 0.8) - 0.5) * 3.0 * Math.min(1.0, 5.0 * t * (1 - t));
                int target = (int) Math.round(bed + (natural - bed) * t + hump + ripple);
                if (inLane) {
                    target = Math.min(target, bed);
                }
                if (firm.contains(x, z)) {
                    target = bed;
                }
                if (deck.contains(x, z)) {
                    // under the jetty the bed shelves up toward the bank instead of meeting it in a wall
                    int shelf = bed + (z - deck.z1()) + (NaturalPlan.hash(seed ^ 0x15L, x, z) < 0.3 ? -1 : 0);
                    target = Math.min(waterTop - 1, Math.max(bed, shelf));
                }
                if (wet || inLane) {
                    target = Math.min(target, waterTop - 1);
                } else if (target >= natural) {
                    continue;
                }
                if (target == natural) {
                    soften(shape, seed, x, z, natural, waterTop);
                    continue;
                }
                if (target > natural && !wet) {
                    continue;
                }
                for (int y = Math.min(natural, target) + 1; y <= Math.max(natural, waterTop + 1); y++) {
                    if (y <= target) {
                        shape.set(x, y, z, Material.SAND);
                    } else if (y <= waterTop) {
                        shape.set(x, y, z, water);
                    } else if (!shape.block(x, y, z).getType().isAir()) {
                        shape.set(x, y, z, Material.AIR);
                    }
                }
                Material top = bedMaterial(seed, x, z);
                shape.set(x, target, z, target >= waterTop && top == Material.CLAY ? Material.SAND : top);
                for (int y = target - 1; y >= target - 2; y--) {
                    Material below = shape.block(x, y, z).getType();
                    if (below.isAir() || SiteShaping.groundBlock(shape.block(x, y, z))) {
                        shape.set(x, y, z, riser(seed, x, y, z));
                    }
                }
            }
        }
    }

    /**
     * Dry columns within two of the water become beach: the top two blocks turn to sand, so the edge the water meets
     * is a sand rim and never a dirt step.
     */
    private static void beach(SiteShaping shape, DemoSite.Rect area, int waterTop) {
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                int ground = shape.ground(x, z);
                if (ground < waterTop || ground > waterTop + 1 || shape.surface(x, z) > ground) {
                    continue;
                }
                boolean shore = false;
                for (int dx = -2; dx <= 2 && !shore; dx++) {
                    for (int dz = -2; dz <= 2 && !shore; dz++) {
                        shore = shape.block(x + dx, shape.ground(x + dx, z + dz) + 1, z + dz).getType() == Material.WATER;
                    }
                }
                if (!shore) {
                    continue;
                }
                for (int y = ground; y >= ground - 1; y--) {
                    Material type = shape.block(x, y, z).getType();
                    if (type == Material.GRASS_BLOCK || type == Material.DIRT || type == Material.COARSE_DIRT) {
                        shape.set(x, y, z, Material.SAND);
                    }
                }
                Material above = shape.block(x, ground + 1, z).getType();
                if (SiteShaping.vegetation(above) && !above.isAir()) {
                    shape.set(x, ground + 1, z, Material.AIR);
                    if (shape.block(x, ground + 2, z).getType() == Material.TALL_GRASS || SiteShaping.vegetation(shape.block(x, ground + 2, z).getType())) {
                        shape.set(x, ground + 2, z, Material.AIR);
                    }
                }
            }
        }
    }

    /**
     * The low bank face under the jetty's land end, left standing by the dug water, becomes mixed lake sediment with a
     * few stones bedded in it, and seagrass takes the shelf in front.
     */
    private static void underDeck(SiteShaping shape, DemoSite.Rect deck, int bed, int waterTop) {
        long seed = shape.seed() ^ 0xDEC4L;
        for (int x = deck.x1() - 2; x <= deck.x2() + 2; x++) {
            for (int z = deck.z1(); z <= deck.z2() + 1; z++) {
                for (int y = bed; y < waterTop; y++) {
                    Block block = shape.block(x, y, z);
                    if (SiteShaping.groundBlock(block) && shape.block(x, y, z - 1).isLiquid()) {
                        shape.set(x, y, z, NaturalPlan.hash(seed, x, y * 7 + z) < 0.12 ? Material.MOSSY_COBBLESTONE : riser(seed, x, y, z));
                    }
                }
                int ground = shape.ground(x, z);
                if (z <= deck.z2() && Math.abs(x) > 1 && shape.block(x, ground + 1, z).getType() == Material.WATER && shape.block(x, ground + 2, z).isLiquid()
                        && NaturalPlan.hash(seed ^ 0x5EL, x, z) < 0.35) {
                    shape.set(x, ground + 1, z, Material.SEAGRASS);
                }
            }
        }
    }

    /** Sediment exposed in a bank or step: sand with lenses of gravel, clay, silt and the odd stone, tilted so no layer runs level. */
    private static Material riser(long seed, int x, int y, int z) {
        double lens = SiteShaping.noise(seed ^ 0x31L, (x + y * 0.7) / 3.0 + 0.2, (z - y * 0.5) / 3.0 + 0.6) * 0.85
                + NaturalPlan.hash(seed ^ 0x32L, x * 3 + y, z) * 0.15;
        if (lens < 0.34) {
            return Material.SAND;
        }
        if (lens < 0.47) {
            return Material.GRAVEL;
        }
        if (lens < 0.58) {
            return Material.CLAY;
        }
        if (lens < 0.68) {
            return Material.COARSE_DIRT;
        }
        if (lens < 0.76) {
            return Material.MUD;
        }
        if (lens < 0.84) {
            return Material.DIRT;
        }
        return lens < 0.92 ? Material.ANDESITE : Material.STONE;
    }

    /** A natural bed cell left at its height: bare stone or dirt under water becomes the lake's sand, gravel or clay. */
    private static void soften(SiteShaping shape, long seed, int x, int z, int ground, int waterTop) {
        if (ground >= waterTop || !shape.block(x, ground + 1, z).isLiquid()) {
            return;
        }
        Material type = shape.block(x, ground, z).getType();
        if (type == Material.STONE || type == Material.ANDESITE || type == Material.DIORITE || type == Material.GRANITE
                || type == Material.TUFF || type == Material.DIRT || type == Material.COBBLESTONE || type == Material.GRASS_BLOCK) {
            shape.set(x, ground, z, bedMaterial(seed, x, z));
        }
    }

    /** Sand with drifts of gravel and patches of clay, the patches warped so none is a round blob. */
    private static Material bedMaterial(long seed, int x, int z) {
        double warp = (SiteShaping.noise(seed ^ 0x21L, x / 6.0 + 0.2, z / 6.0 + 0.9) - 0.5) * 4.0;
        double patch = SiteShaping.noise(seed ^ 0x2545F4914F6CDD1DL, (x + warp) / 4.0, (z - warp) / 4.0) * 0.8
                + NaturalPlan.hash(seed, x, z) * 0.2;
        return patch < 0.58 ? Material.SAND : patch < 0.8 ? Material.GRAVEL : Material.CLAY;
    }

    /**
     * Seagrass in drifts where the water is two or more deep, kelp only in the deeper water away from the starts and
     * the lanes, and three or four clusters of sea pickles on the bed beside each start, the light a swimmer finds there
     * at night.
     */
    private static void underwater(SiteShaping shape, List<DemoSite.Rect> lanes, List<SiteShaping.Point> starts, DemoSite.Rect deck, int waterTop) {
        long seed = shape.seed() ^ 0x5EA6L;
        DemoSite.Rect area = lanes.getFirst();
        for (DemoSite.Rect lane : lanes) {
            area = new DemoSite.Rect(Math.min(area.x1(), lane.x1()), Math.min(area.z1(), lane.z1()), Math.max(area.x2(), lane.x2()),
                    Math.max(area.z2(), lane.z2()));
        }
        SiteShaping.Mask beds = SiteShaping.Mask.of(area.grow(BASIN_REACH + 4)).minus(deck.grow(1));
        Random random = new Random(seed);
        for (SiteShaping.Point point : NaturalPlan.drift(beds, 0.22, 5.0, seed)) {
            int ground = shape.ground(point.x(), point.z());
            int depth = waterTop - ground;
            if (depth < 2 || !shape.block(point.x(), ground + 1, point.z()).getType().equals(Material.WATER)) {
                continue;
            }
            Material floor = shape.block(point.x(), ground, point.z()).getType();
            if (floor != Material.SAND && floor != Material.GRAVEL && floor != Material.CLAY && floor != Material.DIRT) {
                continue;
            }
            boolean inLane = false;
            for (DemoSite.Rect lane : lanes) {
                inLane |= lane.grow(1).contains(point.x(), point.z());
            }
            double nearStart = Double.MAX_VALUE;
            boolean ahead = false;
            for (SiteShaping.Point start : starts) {
                nearStart = Math.min(nearStart, Math.hypot(point.x() - start.x(), point.z() - start.z()));
                // the swimmer's first strokes go north from the start: nothing grows in that line of sight
                ahead |= Math.abs(point.x() - start.x()) <= 1 && point.z() <= start.z() + 1 && point.z() >= start.z() - 7;
            }
            if (nearStart < 3 || ahead || inLane && random.nextDouble() < 0.6) {
                continue;
            }
            if (!inLane && nearStart > 9 && depth >= 4 && random.nextDouble() < 0.35) {
                int height = 1 + random.nextInt(Math.min(4, depth - 2));
                for (int dy = 1; dy <= height; dy++) {
                    shape.set(point.x(), ground + dy, point.z(), dy == height ? Material.KELP : Material.KELP_PLANT);
                }
            } else if (depth >= 3 && random.nextDouble() < 0.25) {
                shape.set(point.x(), ground + 1, point.z(), Material.TALL_SEAGRASS.createBlockData("[half=lower]"));
                shape.set(point.x(), ground + 2, point.z(), Material.TALL_SEAGRASS.createBlockData("[half=upper]"));
            } else {
                shape.set(point.x(), ground + 1, point.z(), Material.SEAGRASS);
            }
        }
        int[][] pickles = {{-4, -1}, {4, -3}, {-4, -5}, {3, 2}};
        for (SiteShaping.Point start : starts) {
            for (int index = 0; index < pickles.length; index++) {
                pickle(shape, start.x() + pickles[index][0], start.z() + pickles[index][1], 3 + index % 2);
            }
        }
    }

    private static void pickle(SiteShaping shape, int x, int z, int count) {
        int ground = shape.ground(x, z);
        Block cell = shape.block(x, ground + 1, z);
        if (cell.getType() != Material.WATER && !SiteShaping.vegetation(cell.getType()) || !shape.block(x, ground + 2, z).isLiquid()) {
            return;
        }
        SeaPickle pickle = (SeaPickle) Material.SEA_PICKLE.createBlockData();
        pickle.setPickles(count);
        pickle.setWaterlogged(true);
        cell.setBlockData(pickle, false);
    }

    /** A plank deck at the deck height on spruce fence piles standing in the water, mooring posts with lanterns at its end. */
    private static void jetty(SiteShaping shape, DemoSite.Rect deck, int deckTop) {
        for (int x = deck.x1(); x <= deck.x2(); x++) {
            for (int z = deck.z1(); z <= deck.z2(); z++) {
                shape.set(x, deckTop, z, PLANKS);
            }
        }
        for (int pileX : PILES_X) {
            for (int z = deck.z1(); z < deck.z2(); z++) {
                for (int y = deckTop - 1; y >= deckTop - 6; y--) {
                    Block block = shape.block(pileX, y, z);
                    if (block.getType() != Material.WATER && !block.getType().isAir() && !SiteShaping.vegetation(block.getType())) {
                        break;
                    }
                    BlockData pile = PILE.createBlockData();
                    ((Waterlogged) pile).setWaterlogged(block.getType() != Material.AIR);
                    block.setBlockData(pile, false);
                }
            }
        }
        for (int x : new int[] {deck.x1(), deck.x2()}) {
            shape.set(x, deckTop + 1, deck.z1(), PILE);
            shape.set(x, deckTop + 2, deck.z1(), Material.LANTERN.createBlockData("[hanging=false]"));
        }
        // lanterns hung under the deck edge light the water a swimmer starts in, clear of the start column
        for (int x : new int[] {deck.x1() + 1, deck.x2() - 1}) {
            shape.set(x, deckTop - 1, deck.z1(), Material.LANTERN.createBlockData("[hanging=true,waterlogged=true]"));
        }
    }

    /**
     * Home bank: a path worn from the jetty up the bank into the meadow, a small fishing hut beside it with its door to
     * the path, the site's first prop cluster by the door, and the lamp the start gets.
     */
    private static void home(SiteShaping shape, Nature nature, BuildingKit kit, DemoSite.Viewpoint viewpoint) {
        nature.path(HOME_PATH, 0.9, 1.5, 3.0);
        NaturalPlan.Building plan = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 0), HUT_LOT, shape.seed());
        DemoSite.Rect footprint = plan.footprint();
        int floor = shape.ground((footprint.x1() + footprint.x2()) / 2, (footprint.z1() + footprint.z2()) / 2) + 1;
        WaterTerrain.fell(shape, footprint.grow(2), floor - 2, floor + 10);
        shape.clearVegetation(footprint.grow(1), floor - 2, floor + 10, false);
        DemoSite.Rect walls = kit.build(plan, floor, BlockFace.WEST, BuildingKit.Style.TIMBER);
        int midZ = (walls.z1() + walls.z2()) / 2;
        nature.hangingLantern(walls.x1() + 1, floor + plan.wallHeight() - 2, midZ);
        nature.trample(new SiteShaping.Point(walls.x1() - 1, midZ), 2.2);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x1() - 2, walls.z2() + 1, BlockFace.WEST);
        nature.startLamp(viewpoint, PILE);
        SiteShaping.Mask bank = new SiteShaping.Mask(EAST_BANK);
        for (int x = EAST_BANK.x1(); x <= EAST_BANK.x2(); x++) {
            for (int z = EAST_BANK.z1(); z <= EAST_BANK.z2(); z++) {
                int ground = shape.ground(x, z);
                bank.put(x, z, ground >= 3 && shape.block(x, ground, z).getType() == Material.GRASS_BLOCK && shape.block(x, ground + 1, z).getType().isAir());
            }
        }
        bank.minus(HUT_LOT.grow(2));
        nature.trees(bank, 6, 4.5, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK, Nature.Species.SPRUCE));
    }

    /**
     * West cove: a beach path along the bend, a campfire with log seats where the sand meets the grass, the site's
     * second prop cluster beside it, boulders at the water line, a fallen log, reeds on the bank and a wooded rise
     * behind. The lamp stands on the beach on the side away from the band cameras.
     */
    private static void westCove(SiteShaping shape, Nature nature, BuildingKit kit, DemoSite.Viewpoint viewpoint) {
        nature.path(BEACH_PATH, 0.8, 1.5, 3.0);
        int ax = viewpoint.at().x();
        int az = viewpoint.at().z();
        nature.campfire(ax - 10, az + 6, true);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), ax - 13, az + 2, BlockFace.EAST);
        lampOnBank(shape, nature, ax - 6, az + 3);
        boulder(shape, ax - 8, az - 6, 2, 0);
        boulder(shape, ax - 13, az - 13, 3, 1);
        boulder(shape, ax - 2, az + 9, 1, 2);
        Material[] bedStones = {Material.MOSSY_COBBLESTONE, Material.ANDESITE, Material.STONE, Material.TUFF};
        WaterTerrain.boulder(shape, ax - 6, az - 16, 2, false, bedStones);
        WaterTerrain.boulder(shape, ax + 7, az - 10, 2, true, bedStones);
        sunkenLog(shape, ax - 6, az - 12, 5, false);
        fallenLog(shape, ax - 16, az + 13, 4);
        reeds(shape, new DemoSite.Rect(ax - 12, az - 16, ax + 10, az + 12), new DemoSite.Rect(ax - 4, az - 32, ax + 4, az + 1));
        SiteShaping.Mask rise = new SiteShaping.Mask(WEST_RISE);
        for (int x = WEST_RISE.x1(); x <= WEST_RISE.x2(); x++) {
            for (int z = WEST_RISE.z1(); z <= WEST_RISE.z2(); z++) {
                int ground = shape.ground(x, z);
                rise.put(x, z, ground >= 3 && !shape.block(x, ground + 1, z).isLiquid() && shape.block(x, ground, z).getType() == Material.GRASS_BLOCK);
            }
        }
        nature.trees(rise, 7, 5.0, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.SPRUCE));
    }

    /** A lamp post on the first dry, level column found walking from (x, z) away from the water, toward the west bank. */
    private static void lampOnBank(SiteShaping shape, Nature nature, int x, int z) {
        for (int step = 0; step < 12; step++) {
            int cx = x - step;
            int ground = shape.ground(cx, z);
            if (!shape.block(cx, ground + 1, z).isLiquid() && ground >= 2) {
                nature.lampPost(cx, z, PILE, false);
                return;
            }
        }
    }

    /** A low lump of mossy cobble, andesite and stone sitting in the sand, wider than tall. */
    private static void boulder(SiteShaping shape, int x, int z, int size, int variant) {
        Material[] stones = {Material.MOSSY_COBBLESTONE, Material.ANDESITE, Material.STONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE};
        long seed = shape.seed() ^ (x * 31L + z);
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                double reach = Math.hypot(dx, dz) + NaturalPlan.hash(seed, dx, dz) * 0.9;
                if (reach > size + 0.3) {
                    continue;
                }
                int ground = shape.ground(x + dx, z + dz);
                int height = reach < size * 0.5 ? 2 : 1;
                for (int dy = 1; dy <= height; dy++) {
                    Material stone = stones[(int) (NaturalPlan.hash(seed ^ dy, dx + variant, dz) * stones.length)];
                    Block cell = shape.block(x + dx, ground + dy, z + dz);
                    if (cell.isLiquid() || cell.getType().isAir() || SiteShaping.vegetation(cell.getType())) {
                        shape.set(x + dx, ground + dy, z + dz, stone);
                    }
                }
            }
        }
    }

    /** An old trunk lying along the bank with moss on it. */
    private static void fallenLog(SiteShaping shape, int x, int z, int length) {
        for (int dx = 0; dx < length; dx++) {
            int ground = shape.ground(x + dx, z);
            Block cell = shape.block(x + dx, ground + 1, z);
            if (cell.isLiquid()) {
                return;
            }
            Orientable log = (Orientable) Material.OAK_LOG.createBlockData();
            log.setAxis(Axis.X);
            cell.setBlockData(log, false);
            if (NaturalPlan.hash(shape.seed(), x + dx, z) < 0.5) {
                shape.set(x + dx, ground + 2, z, Material.MOSS_CARPET);
            }
        }
    }

    /** Sugar cane on dry bank cells touching the water, in a few clumps, kept out of the lane's line of sight. */
    private static void reeds(SiteShaping shape, DemoSite.Rect area, DemoSite.Rect clear) {
        SiteShaping.Mask mask = SiteShaping.Mask.of(area).minus(clear);
        int planted = 0;
        for (SiteShaping.Point point : NaturalPlan.drift(mask, 0.3, 3.0, shape.seed() ^ 0xCA4EL)) {
            int x = point.x();
            int z = point.z();
            int ground = shape.ground(x, z);
            if (shape.surface(x, z) > ground || !shape.block(x, ground + 1, z).getType().isAir()) {
                continue;
            }
            Material soil = shape.block(x, ground, z).getType();
            boolean waterSide = false;
            for (BlockFace face : new BlockFace[] {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block side = shape.block(x + face.getModX(), ground, z + face.getModZ());
                waterSide |= side.getType() == Material.WATER;
            }
            if (!waterSide || soil != Material.SAND && soil != Material.GRASS_BLOCK && soil != Material.DIRT) {
                continue;
            }
            int height = 1 + (int) (NaturalPlan.hash(shape.seed(), x, z) * 3);
            for (int dy = 1; dy <= height; dy++) {
                shape.set(x, ground + dy, z, Material.SUGAR_CANE);
            }
            if (++planted >= 14) {
                return;
            }
        }
    }

    /** The bank's own plants in drifts on every dry column near the two places, off the paths and the band volumes. */
    private static void regrow(SiteShaping shape, Nature nature, List<DemoSite.Rect> keepOut) {
        DemoSite.Rect area = new DemoSite.Rect(-40, -40, 16, 24);
        SiteShaping.Mask land = new SiteShaping.Mask(area);
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                int ground = shape.ground(x, z);
                land.put(x, z, shape.block(x, ground, z).getType() == Material.GRASS_BLOCK && shape.block(x, ground + 1, z).getType().isAir());
            }
        }
        for (DemoSite.Rect rect : keepOut) {
            land.minus(rect);
        }
        nature.flora(land, 0.3, 5.0, null);
    }
}
