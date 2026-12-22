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
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

/**
 * A river bend, three places on it. Home is the meadow on the inside of the bend, a step above the water, with a mud
 * brick hut on the terrace behind it and a path down to the water. Cutbank is the outside of the west reach, where the
 * river has undercut the rising meadow into a slumped earth bank: its height follows the ground behind it, its face
 * leans back and breaks forward, lenses of gravel, clay and sand show in the soil, roots hang from the turf lip and
 * slumped soil lies at its foot. Far-bank is the low point bar on the north side, sand and gravel washed up against the
 * meadow under the wood. Mud lines the water's edge, sand and gravel come and go along it in lenses, reeds grow in clumps.
 */
public final class RiverbankDresser implements SiteDresser {
    private static final int REACH = 6;
    private static final double RELIEF = 0.6;
    private static final int RIVER_TOP = -2;
    private static final DemoSite.Rect HUT_LOT = new DemoSite.Rect(-31, -3, -22, 5);
    private static final List<SiteShaping.Point> TO_WATER = List.of(new SiteShaping.Point(-23, 1), new SiteShaping.Point(-14, 1),
            new SiteShaping.Point(-6, -4), new SiteShaping.Point(-1, -11));
    private static final DemoSite.Rect WEST_SLOPE = new DemoSite.Rect(-50, -8, -24, 20);
    private static final DemoSite.Rect WOOD_EDGE = new DemoSite.Rect(-4, -56, 28, -48);
    /** A copse on the rise south of home, the backdrop the home cameras look into. */
    private static final DemoSite.Rect SOUTH_COPSE = new DemoSite.Rect(-14, 10, 14, 18);
    private static final DemoSite.Rect BANK_AREA = new DemoSite.Rect(-52, -50, 30, 4);
    /** The cut bank's west and east ends and the columns the excavation props stand in front of. */
    private static final int CUT_WEST = -52;
    private static final int CUT_EAST = -24;
    private static final int PROPS_WEST = -46;
    private static final int PROPS_EAST = -34;
    /** The z of the face foot in front of the props, one row behind the cutbank pad. */
    private static final int CUT_FRONT = -32;
    private static final Set<Material> SOFT = Set.of(Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT,
            Material.ROOTED_DIRT, Material.SAND, Material.GRAVEL, Material.MUD, Material.CLAY, Material.PODZOL);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        BuildingKit kit = new BuildingKit(shape);
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            WaterTerrain.fell(shape, pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear());
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), true);
            // the cutbank pad never eases the rise behind it down: that rise is the bank
            boolean underBank = pad.rect().z1() > CUT_FRONT && pad.rect().x1() >= CUT_WEST && pad.rect().x2() <= CUT_EAST;
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> !wet(shape, x, z) && !(underBank && z <= CUT_FRONT));
            WaterTerrain.buryGrass(shape, pad.rect().grow(REACH + 1), pad.y() - 8, pad.y() + 2);
        }
        DemoSite.Viewpoint cutbank = site.viewpoint("cutbank");
        DemoSite.Viewpoint farBank = site.viewpoint("far-bank");
        List<DemoSite.Rect> keepOut = new ArrayList<>(cores);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keepOut.add(band.rect());
        }
        keepOut.add(HUT_LOT.grow(2));
        warpSlopes(shape, site, keepOut);
        cutBank(shape, nature, cutbank, cores);
        bank(shape, BANK_AREA, cores);
        pointBar(shape, farBank);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            WaterTerrain.fell(shape, band.rect().grow(1), band.y1(), band.y2() + 2);
            WaterTerrain.clearTallPlants(shape, band.rect(), band.y1() - 1, band.y2());
        }
        hut(shape, nature, kit);
        nature.path(TO_WATER, 0.8, 1.5, 3.0);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), farBank.at().x() - 11, farBank.at().z() - 9, BlockFace.EAST);
        WaterTerrain.fallenLog(shape, farBank.at().x() + 10, farBank.at().z() - 7, 5, false, Material.OAK_LOG);
        WaterTerrain.fallenLog(shape, -16, 9, 4, true, Material.BIRCH_LOG);
        WaterTerrain.boulder(shape, farBank.at().x() - 4, farBank.at().z() - 10, 1, true, Material.ANDESITE, Material.MOSSY_COBBLESTONE, Material.STONE);
        WaterTerrain.boulder(shape, -12, 10, 2, true, Material.MOSSY_COBBLESTONE, Material.ANDESITE, Material.COBBLESTONE, Material.STONE);
        reeds(shape, BANK_AREA, keepOut);
        regrow(shape, nature, site, keepOut);
        nature.trees(soil(shape, WEST_SLOPE, keepOut), 6, 6.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        nature.trees(soil(shape, WOOD_EDGE, keepOut), 6, 5.0, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.DARK_OAK));
        nature.trees(soil(shape, SOUTH_COPSE, keepOut), 7, 4.5, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.DARK_OAK));
        WaterTerrain.keepWater(shape, site.workZones());
        WaterTerrain.dropOrphanLeaves(shape, site.ringBounds());
        WaterTerrain.settleRing(shape, site);
    }

    private static boolean wet(SiteShaping shape, int x, int z) {
        return shape.surface(x, z) > shape.ground(x, z);
    }

    /** The meadow slopes around the bend lose their straight one-block lips: contours bent, falls kept. */
    private static void warpSlopes(SiteShaping shape, DemoSite site, List<DemoSite.Rect> keepOut) {
        DemoSite.Box box = site.snapshotVolume();
        SiteShaping.Mask area = SiteShaping.Mask.of(new DemoSite.Rect(box.x1(), box.z1(), box.x2(), box.z2()));
        for (DemoSite.Rect rect : keepOut) {
            area.minus(rect.grow(2));
        }
        for (DemoSite.Pad pad : site.pads()) {
            area.minus(pad.rect().grow(REACH + 1));
        }
        WaterTerrain.warp(shape, area, 3.0, 7.0, 1, shape.seed() ^ 0x3A4BL);
    }

    // ---- cut bank ----

    /** How far north of {@link #CUT_FRONT} the face foot stands at a column: none in front of the props, more toward the ends. */
    private static int recess(long seed, int x) {
        int away = Math.max(0, Math.max(PROPS_WEST - x, x - PROPS_EAST));
        double wander = SiteShaping.noise(seed ^ 0x11L, x / 4.0 + 0.3, 0.7) * 1.8;
        return (int) Math.round(Math.min(4.0, away * 0.55) + (away > 0 ? wander : wander * 0.4));
    }

    /**
     * The undercut bank. For each column from the west end to the east end the face foot stands {@link #recess} behind
     * the line; every row up leans back by a share that wanders along the bank, single cells step a block in or out, and
     * where the river has undercut it the bottom row is cut a block deeper than the one above. The top is the meadow's own
     * height, so the bank stands two to five high. Three cells behind the face take the bank's soil in tilted lenses; a
     * turf lip overhangs in places with roots under it; slumped soil lies at the foot; the strand in front is cut to the
     * foot's level and left to {@link #bank}.
     */
    private static void cutBank(SiteShaping shape, Nature nature, DemoSite.Viewpoint cutbank, List<DemoSite.Rect> cores) {
        long seed = shape.seed() ^ 0xC07BL;
        int floor = cutbank.at().y() - 1;
        SiteShaping.Mask lip = new SiteShaping.Mask(new DemoSite.Rect(CUT_WEST, CUT_FRONT - 12, CUT_EAST, CUT_FRONT));
        for (int x = CUT_WEST; x <= CUT_EAST; x++) {
            int front = CUT_FRONT - recess(seed, x);
            int top = shape.ground(x, front - 1);
            int height = top - floor;
            if (height < 2) {
                continue;
            }
            double lean = 0.2 + 0.45 * SiteShaping.noise(seed ^ 0x21L, x / 5.0 + 0.1, 0.4);
            int[] faces = new int[height + 1];
            for (int row = 1; row <= height; row++) {
                int jitter = NaturalPlan.hash(seed ^ row * 131L, x, row) < 0.18 ? 1 : NaturalPlan.hash(seed ^ row * 71L, x, row) < 0.18 ? -1 : 0;
                faces[row] = front - (int) Math.floor((row - 1) * lean) + jitter;
                if (row > 1) {
                    faces[row] = Math.max(faces[row - 1] - 2, Math.min(faces[row - 1] + 1, faces[row]));
                }
                while (inCore(cores, x, faces[row])) {
                    faces[row]--;
                }
            }
            if (height >= 3 && SiteShaping.noise(seed ^ 0x31L, x / 3.0 + 0.5, 0.2) > 0.6) {
                faces[1] = Math.min(faces[1], faces[2] - 1);
            }
            for (int row = 1; row <= height; row++) {
                int y = floor + row;
                for (int z = faces[row] + 1; z <= front + 3; z++) {
                    if (!inCore(cores, x, z) && !shape.block(x, y, z).getType().isAir()) {
                        shape.set(x, y, z, Material.AIR);
                    }
                }
                for (int z = faces[row] - 2; z <= faces[row]; z++) {
                    Material material = soil(seed, x, y, z, row, height);
                    boolean loose = material == Material.GRAVEL || material == Material.SAND;
                    shape.set(x, y, z, loose && shape.block(x, y - 1, z).getType().isAir() ? Material.DIRT : material);
                }
            }
            for (int z = faces[height] - 3; z <= faces[height]; z++) {
                if (shape.block(x, top + 1, z).getType().isAir()) {
                    shape.set(x, top, z, Material.GRASS_BLOCK);
                }
            }
            if (faces[height] > faces[height - 1]) {
                hangRoots(shape, x, top - 1, faces[height]);
            } else if (height >= 3 && SiteShaping.noise(seed ^ 0x41L, x / 2.5 + 0.9, 0.6) > 0.62 && shape.block(x, top - 1, faces[height] + 1).getType().isAir()) {
                shape.set(x, top, faces[height] + 1, Material.GRASS_BLOCK);
                hangRoots(shape, x, top - 1, faces[height] + 1);
            }
            strand(shape, seed, x, faces[1] + 1, floor, cores);
            talus(shape, seed, x, faces[1], floor, cores);
            for (int z = faces[height] - 6; z <= faces[height]; z++) {
                lip.put(x, z, true);
            }
        }
        nature.flora(lip, 0.4, 3.0, null);
    }

    private static boolean inCore(List<DemoSite.Rect> cores, int x, int z) {
        for (DemoSite.Rect core : cores) {
            if (core.contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The soil of the bank at a cell: turf and roots in the top two rows, then dirt with coarse patches, cut by tilted
     * lenses of gravel, clay and sand (the lens field runs across x, y and z together, so no contact is level) and a
     * little packed mud; sand and gravel lie thicker near the foot, where the river laid them.
     */
    private static Material soil(long seed, int x, int y, int z, int row, int height) {
        if (row == height) {
            return Material.DIRT;
        }
        if (row == height - 1) {
            return NaturalPlan.hash(seed ^ 0x51L, x * 7 + z, y) < 0.55 ? Material.ROOTED_DIRT : Material.DIRT;
        }
        double tilt = x * 0.55 + z * 0.35;
        double lens = SiteShaping.noise(seed ^ 0x61L, (x + y * 1.3) / 3.4 + 0.2, (y * 1.9 + tilt * 0.4) / 2.3 + 0.6);
        double second = SiteShaping.noise(seed ^ 0x62L, (x - y * 0.8) / 2.6 + 0.4, (z + y * 1.5) / 2.1 + 0.3);
        double grain = NaturalPlan.hash(seed ^ 0x63L, x * 13 + y, z);
        boolean low = row <= 2;
        if (lens > (low ? 0.66 : 0.74)) {
            return Material.GRAVEL;
        }
        if (lens < 0.2) {
            return Material.CLAY;
        }
        if (second > (low ? 0.68 : 0.78)) {
            return Material.SAND;
        }
        if (second < 0.17) {
            return Material.PACKED_MUD;
        }
        return grain < 0.22 ? Material.COARSE_DIRT : grain < 0.3 ? Material.ROOTED_DIRT : Material.DIRT;
    }

    private static void hangRoots(SiteShaping shape, int x, int y, int z) {
        if (shape.block(x, y, z).getType().isAir() && !shape.block(x, y + 1, z).getType().isAir()) {
            shape.set(x, y, z, Material.HANGING_ROOTS);
        }
    }

    /** The strand in front of the face foot is cut down to the foot's level, as far south as it stands above it. */
    private static void strand(SiteShaping shape, long seed, int x, int from, int floor, List<DemoSite.Rect> cores) {
        for (int z = from; z <= from + 6; z++) {
            if (inCore(cores, x, z) || wet(shape, x, z)) {
                return;
            }
            int ground = shape.ground(x, z);
            boolean bare = ground == floor && !SOFT.contains(shape.block(x, floor, z).getType());
            if (ground < floor || ground == floor && !bare) {
                continue;
            }
            for (int y = ground; y > floor; y--) {
                shape.set(x, y, z, Material.AIR);
            }
            shape.set(x, floor, z, NaturalPlan.hash(seed ^ 0x71L, x, z) < 0.5 ? Material.COARSE_DIRT : Material.DIRT);
        }
    }

    /** Soil slumped from the face: a heap one or two high a cell or three out from the foot, thinning with distance. */
    private static void talus(SiteShaping shape, long seed, int x, int foot, int floor, List<DemoSite.Rect> cores) {
        Material[] slump = {Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.DIRT, Material.GRAVEL};
        for (int distance = 1; distance <= 3; distance++) {
            int z = foot + distance;
            if (inCore(cores, x, z) || wet(shape, x, z)) {
                return;
            }
            double heap = SiteShaping.noise(seed ^ 0x81L, x / 2.2 + 0.4, distance / 1.7) * 2.6 - distance * 0.75;
            int height = (int) Math.floor(heap);
            for (int dy = 1; dy <= height; dy++) {
                Material piece = slump[(int) (NaturalPlan.hash(seed ^ 0x82L, x * 5 + dy, z) * slump.length)];
                shape.set(x, floor + dy, z, piece == Material.GRAVEL && dy > 1 ? Material.COARSE_DIRT : piece);
            }
        }
    }

    // ---- banks ----

    /**
     * The water's edge: mud where the bank meets the water, sand and gravel in lenses that come and go along the river,
     * each lens a noise field over the bank so its edge wanders, thicker where the bank lies low beside the water. The
     * pad cores keep their turf.
     */
    private static void bank(SiteShaping shape, DemoSite.Rect area, List<DemoSite.Rect> cores) {
        long seed = shape.seed() ^ 0x9E3779B97F4A7C15L;
        DemoSite.Rect scan = area.grow(6);
        int depthZ = scan.z2() - scan.z1() + 1;
        boolean[] wetMap = new boolean[(scan.x2() - scan.x1() + 1) * depthZ];
        for (int x = scan.x1(); x <= scan.x2(); x++) {
            for (int z = scan.z1(); z <= scan.z2(); z++) {
                wetMap[(x - scan.x1()) * depthZ + (z - scan.z1())] = wet(shape, x, z);
            }
        }
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                if (inCore(cores, x, z)) {
                    continue;
                }
                int ground = shape.ground(x, z);
                Block top = shape.block(x, ground, z);
                if (wetMap[(x - scan.x1()) * depthZ + (z - scan.z1())]) {
                    int depth = shape.surface(x, z) - ground;
                    if (depth <= 1 && distance(wetMap, scan, x, z, 1, false) <= 1.5 && top.getType() != Material.SAND) {
                        top.setType(SiteShaping.noise(seed, x / 2.7 + 0.3, z / 2.7 + 0.6) < 0.6 ? Material.MUD : Material.CLAY, false);
                    }
                    continue;
                }
                Material type = top.getType();
                if (type != Material.GRASS_BLOCK && type != Material.DIRT && type != Material.COARSE_DIRT) {
                    continue;
                }
                double water = distance(wetMap, scan, x, z, 5, true);
                int rise = ground - RIVER_TOP;
                if (water > 5 || rise > 2) {
                    continue;
                }
                double sand = SiteShaping.noise(seed ^ 0x3L, x / 4.3 + 0.4, z / 3.1 + 0.1);
                double gravel = SiteShaping.noise(seed ^ 0x4L, x / 3.6 + 0.8, z / 2.9 + 0.5);
                double reach = water - rise * 0.6;
                Material material;
                if (reach < 1.3 && rise <= 0 && sand < 0.55) {
                    material = Material.MUD;
                } else if (reach < 1.0 + sand * 3.4 && sand > 0.42) {
                    material = Material.SAND;
                } else if (reach < 0.8 + gravel * 2.8 && gravel > 0.6) {
                    material = Material.GRAVEL;
                } else {
                    continue;
                }
                top.setType(material, false);
                Block above = shape.block(x, ground + 1, z);
                if (SiteShaping.vegetation(above.getType())) {
                    above.setType(Material.AIR, false);
                }
            }
        }
    }

    /** Euclidean distance from a column to the nearest column whose wetness is {@code wanted}, within reach (else reach + 1). */
    private static double distance(boolean[] wetMap, DemoSite.Rect scan, int x, int z, int reach, boolean wanted) {
        int depthZ = scan.z2() - scan.z1() + 1;
        double best = reach + 1;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int cx = x + dx;
                int cz = z + dz;
                double d = Math.hypot(dx, dz);
                if (d < best && scan.contains(cx, cz) && wetMap[(cx - scan.x1()) * depthZ + (cz - scan.z1())] == wanted) {
                    best = d;
                }
            }
        }
        return best;
    }

    /**
     * The far bank is a point bar: sand washed up from the water's edge over the low meadow, thinning north into the
     * grass along a lobed edge, with gravel lenses in it, and a little grass holding on in the sand.
     */
    private static void pointBar(SiteShaping shape, DemoSite.Viewpoint farBank) {
        long seed = shape.seed() ^ 0xBA4L;
        int ax = farBank.at().x();
        int az = farBank.at().z();
        int floor = farBank.at().y() - 1;
        for (int x = ax - 14; x <= ax + 14; x++) {
            for (int z = az - 12; z <= az + 6; z++) {
                int ground = shape.ground(x, z);
                if (wet(shape, x, z) || ground > floor + 1) {
                    continue;
                }
                Material type = shape.block(x, ground, z).getType();
                if (type != Material.GRASS_BLOCK && type != Material.DIRT && type != Material.COARSE_DIRT) {
                    continue;
                }
                double across = Math.abs(x - ax) / 14.0;
                double inland = (az + 2 - z) / 10.0;
                double edge = 0.55 + 0.45 * SiteShaping.noise(seed, x / 4.5 + 0.2, z / 3.5 + 0.7) - across * across * 0.6;
                if (inland > edge) {
                    continue;
                }
                double lens = SiteShaping.noise(seed ^ 0x1L, x / 3.2 + 0.6, z / 2.6 + 0.1);
                boolean tuft = inland > edge - 0.15 && NaturalPlan.hash(seed ^ 0x2L, x, z) < 0.45;
                Material material = tuft ? Material.GRASS_BLOCK : lens > 0.7 ? Material.GRAVEL : Material.SAND;
                shape.set(x, ground, z, material);
                Block above = shape.block(x, ground + 1, z);
                if (material != Material.GRASS_BLOCK && SiteShaping.vegetation(above.getType()) && !above.isLiquid()) {
                    above.setType(Material.AIR, false);
                    if (SiteShaping.vegetation(shape.block(x, ground + 2, z).getType())) {
                        shape.set(x, ground + 2, z, Material.AIR);
                    }
                }
            }
        }
    }

    // ---- buildings, plants ----

    /**
     * A mud brick hut on the terrace west of home, its door to the path that runs down to the water, the first prop
     * cluster beside the door and a lantern inside it.
     */
    private static void hut(SiteShaping shape, Nature nature, BuildingKit kit) {
        NaturalPlan.Building plan = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 0), HUT_LOT, shape.seed());
        DemoSite.Rect footprint = plan.footprint();
        int floor = shape.ground((footprint.x1() + footprint.x2()) / 2, (footprint.z1() + footprint.z2()) / 2) + 1;
        WaterTerrain.fell(shape, footprint.grow(2), floor - 2, floor + 10);
        shape.clearVegetation(footprint.grow(1), floor - 2, floor + 10, false);
        DemoSite.Rect walls = kit.build(plan, floor, BlockFace.EAST, BuildingKit.Style.MUD);
        int midZ = (walls.z1() + walls.z2()) / 2;
        nature.hangingLantern(walls.x2() - 1, floor + plan.wallHeight() - 2, midZ);
        nature.trample(new SiteShaping.Point(walls.x2() + 1, midZ), 2.2);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x2() + 2, walls.z1() - 1, BlockFace.EAST);
    }

    /** Sugar cane in clumps on dry bank cells touching the water, never inside a pad or a band. */
    private static void reeds(SiteShaping shape, DemoSite.Rect area, List<DemoSite.Rect> keepOut) {
        SiteShaping.Mask mask = SiteShaping.Mask.of(area);
        for (DemoSite.Rect rect : keepOut) {
            mask.minus(rect.grow(1));
        }
        Random random = new Random(shape.seed() ^ 0xCA4EL);
        int planted = 0;
        for (SiteShaping.Point point : NaturalPlan.drift(mask, 0.25, 3.0, shape.seed() ^ 0xCA4EL)) {
            int x = point.x();
            int z = point.z();
            int ground = shape.ground(x, z);
            if (wet(shape, x, z) || !shape.block(x, ground + 1, z).getType().isAir() && !SiteShaping.vegetation(shape.block(x, ground + 1, z).getType())) {
                continue;
            }
            Material soil = shape.block(x, ground, z).getType();
            boolean waterSide = wet(shape, x - 1, z) || wet(shape, x + 1, z) || wet(shape, x, z - 1) || wet(shape, x, z + 1);
            if (!waterSide || soil != Material.GRASS_BLOCK && soil != Material.DIRT && soil != Material.SAND && soil != Material.MUD) {
                continue;
            }
            int height = 1 + random.nextInt(3);
            for (int dy = 1; dy <= height; dy++) {
                shape.set(x, ground + dy, z, Material.SUGAR_CANE);
            }
            if (++planted >= 24) {
                return;
            }
        }
    }

    /** Meadow plants in drifts on every pad outline and the slopes around, a sparse cover on the flat cores. */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, List<DemoSite.Rect> keepOut) {
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.DANDELION, Material.CORNFLOWER), List.of(22, 1, 1));
        SiteShaping.Mask open = soil(shape, BANK_AREA.grow(6), keepOut);
        nature.flora(open, 0.32, 5.0, null);
        for (DemoSite.Pad pad : site.pads()) {
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.16, 4.0, tufts);
        }
    }

    /** Grass columns of the rect with open air above, outside the keep-out rects. */
    private static SiteShaping.Mask soil(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut) {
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
