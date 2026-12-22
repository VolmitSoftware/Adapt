package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Rail;

/**
 * The quarry: a two-bench working cut in the stepped stone hill above the lake. The lower face rises from the pit floor at
 * z -3 to the bench at 8; the upper face rises from the bench at z -9 to about 15, where the natural slope takes over. A
 * haul ramp climbs the east side from the pit to the bench. Both faces are jittered per column and row, stepped out in
 * short ledges, bedded in stone, andesite and tuff with a coal seam, and gather rubble at their feet; the worked notch in
 * the middle of each face (x -3..3) stays flat so the pickaxe sets fill into it and their ore shows. Viewpoints: home on the
 * pit floor, bench on the upper bench, rim at the south end of the pit (the open sets that need room ahead of the actor).
 */
public final class QuarryDresser implements SiteDresser {
    private static final int FACE_Z = -3;
    private static final int LIP = 8;
    private static final int UPPER_Z = -9;
    private static final int UPPER_TOP = 15;
    private static final int BENCH_WEST = -4;
    private static final int RAMP_X1 = 8;
    private static final int RAMP_X2 = 10;
    private static final DemoSite.Rect HUT_LOT = new DemoSite.Rect(-13, 2, -9, 7);
    private static final List<Material> RUBBLE = List.of(Material.COBBLESTONE, Material.COBBLESTONE, Material.GRAVEL, Material.ANDESITE,
            Material.STONE, Material.MOSSY_COBBLESTONE);
    private static final Nature.Flora HILL_FLORA = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN,
            Material.CORNFLOWER, Material.DANDELION, Material.SWEET_BERRY_BUSH), List.of(50, 8, 12, 2, 2, 1));

    @Override
    public void dress(SiteShaping shape) {
        long seed = shape.seed();
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        RockWork.Strata lower = RockWork.Strata.of(seed, 1.5, Material.STONE, Material.ANDESITE, Material.STONE, Material.TUFF, Material.STONE,
                Material.ANDESITE, Material.TUFF);
        RockWork.Strata upper = RockWork.Strata.of(seed ^ 0x99L, 1.7, Material.ANDESITE, Material.STONE, Material.TUFF, Material.STONE,
                Material.ANDESITE, Material.STONE, Material.TUFF).withOre(Material.COAL_ORE, 13.0);
        FieldWork.removeTrees(shape, new DemoSite.Rect(-10, -13, 13, 3), -2, 30);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            FieldWork.removeTrees(shape, band.rect().grow(4), band.y1() - 4, band.y2() + 12);
        }
        massLower(shape, lower);
        massUpper(shape, upper);
        ramp(shape, lower);
        pitEdge(shape, lower);
        NaturalPlan.Face lowerFace = new NaturalPlan.Face(-8, 7, 0, LIP, FACE_Z, 2, 0.3, 1, seed);
        RockWork.FrontLimit lowerLimit = (x, y, front) -> notch(seed, x, y, front, FACE_Z, 0);
        RockWork.face(shape, lowerFace, x -> x <= -8 ? LIP - 1 : lipTop(seed, x), lowerLimit, -1, FACE_Z - 3, lower);
        NaturalPlan.Face upperFace = new NaturalPlan.Face(BENCH_WEST, 10, LIP + 1, UPPER_TOP + 1, UPPER_Z, 2, 0.35, 1, seed ^ 0x55L);
        RockWork.FrontLimit upperLimit = (x, y, front) -> notch(seed ^ 0x55L, x, y, front, UPPER_Z, LIP + 1);
        RockWork.face(shape, upperFace, x -> upperTop(seed, x), upperLimit, UPPER_Z + 1, UPPER_Z - 3, upper);
        bench(shape, seed);
        floors(shape, nature, site, seed);
        haul(shape, seed);
        rails(shape);
        rubble(shape, seed, lowerFace, lowerLimit, upperFace, upperLimit);
        relief(shape, seed, site);
        weather(shape, seed, upperFace, upperLimit);
        hut(shape, nature);
        green(shape, nature, site);
        lights(shape, nature, lowerFace, lowerLimit, upperFace, upperLimit);
        DemoSite.Box all = new DemoSite.Box(-30, -14, -28, 30, 34, 30);
        RockWork.strayLeaves(shape, all);
        RockWork.supportLoose(shape, seed, all);
        RockWork.sealFluids(shape, seed, new DemoSite.Box(-12, -8, -14, 16, 20, 20));
        RockWork.sealLava(shape, seed, all);
    }

    /**
     * The face front around a worked notch: across x -3..3 the low rows stand on {@code base} so the sets' fills sit in
     * the face and a vein on the base plane shows, the notch's edges ragged where a block of the next row stays proud.
     * Either side, up to row 6, the rock steps between the base and a block forward in short staggered ledges, never
     * back behind the base; x 4..5 stays on the base because the set cameras east of the notch stand close to it. Away from the notch the front keeps the planner's ledges and lean but never comes more than
     * a block forward of the base.
     */
    private static int notch(long seed, int x, int y, int front, int base, int floor) {
        int row = y - floor;
        if (Math.abs(x) <= 3 && row <= 4) {
            boolean proud = Math.abs(x) == 3 && row >= 2 && SiteShaping.noise(seed ^ 0xB2L, x / 1.3 + 0.4, row / 1.5 + 0.2) > 0.55;
            return proud ? base + 1 : base;
        }
        if (Math.abs(x) <= 7 && row <= 6) {
            double step = SiteShaping.noise(seed ^ 0xB1L, x / 1.6 + 0.3, row / 2.2 + 0.5);
            boolean clear = x >= 4 && x <= 5;
            return base + (step > 0.48 && !clear ? 1 : 0);
        }
        boolean lean = SiteShaping.noise(seed ^ 0x0E1L, x / 2.2 + 0.7, row / 3.0 + 0.2) > 0.68;
        return Math.max(base - 3, Math.min(lean ? base + 1 : base, front));
    }

    /** The lower face's top row: mostly the bench height, here and there a lip block higher or a chipped edge lower. */
    private static int lipTop(long seed, int x) {
        double roll = SiteShaping.noise(seed ^ 0x11F7L, x / 1.9 + 0.4, 2.5);
        return roll > 0.7 && x <= 2 ? LIP + 1 : roll < 0.3 ? LIP - 1 : LIP;
    }

    /** Top row of the upper face: about 15, broken by a block either way. */
    private static int upperTop(long seed, int x) {
        return UPPER_TOP + (int) Math.round((SiteShaping.noise(seed ^ 0x70L, x / 3.3 + 0.5, 1.5) - 0.5) * 2.6);
    }

    /**
     * The rock under the lower bench: everything from the face line back to z -6 (and to -8 east of the knob) built or cut
     * to the bench height, so the face has solid rock behind it. West of the bench the natural knob stays.
     */
    private static void massLower(SiteShaping shape, RockWork.Strata strata) {
        for (int x = -8; x <= RAMP_X1 - 1; x++) {
            for (int z = -8; z <= FACE_Z; z++) {
                if (z < -6 && x < BENCH_WEST) {
                    continue;
                }
                RockWork.mass(shape, x, z, x <= -8 ? LIP - 1 : LIP, LIP + 24, strata);
            }
        }
        for (int x = RAMP_X1; x <= RAMP_X2; x++) {
            for (int z = -8; z <= -7; z++) {
                RockWork.mass(shape, x, z, LIP, LIP + 24, strata);
            }
        }
    }

    /** Rock behind the upper face up to its top where the natural slope is lower; higher natural rock stays. */
    private static void massUpper(SiteShaping shape, RockWork.Strata strata) {
        for (int x = BENCH_WEST; x <= RAMP_X2 + 1; x++) {
            for (int z = UPPER_Z - 5; z <= UPPER_Z; z++) {
                int natural = shape.ground(x, z);
                int top = upperTop(shape.seed(), x) + (UPPER_Z - z) + (RockWork.hash(shape.seed(), x, 3, z) < 0.3 ? 1 : 0);
                if (natural < top) {
                    RockWork.mass(shape, x, z, top, top, strata);
                }
            }
        }
    }

    /** The pit's east edge cut down to the pit floor so the open sets' cameras over it stand in air. */
    private static void pitEdge(SiteShaping shape, RockWork.Strata strata) {
        for (int x = 7; x <= 13; x++) {
            for (int z = 4; z <= 11; z++) {
                int ground = shape.ground(x, z);
                if (ground > -1) {
                    RockWork.mass(shape, x, z, -1, ground + 12, strata);
                }
            }
        }
    }

    /**
     * The haul ramp up the east side: three wide, a block up per block north from the pit at z 2 to the bench at z -7,
     * cut into the granite hill with its east bank eased back to the natural slope.
     */
    private static void ramp(SiteShaping shape, RockWork.Strata strata) {
        for (int z = -6; z <= 3; z++) {
            int top = Math.max(-1, Math.min(LIP, -1 + (2 - z)));
            for (int x = RAMP_X1; x <= RAMP_X2; x++) {
                RockWork.mass(shape, x, z, top, top + 24, strata);
            }
            for (int x = RAMP_X2 + 1; x <= RAMP_X2 + 3; x++) {
                int natural = shape.ground(x, z);
                int bank = top + (x - RAMP_X2) - 1;
                if (natural < bank) {
                    RockWork.mass(shape, x, z, bank, bank + 24, strata);
                } else if (natural > top + (x - RAMP_X2) * 2) {
                    RockWork.mass(shape, x, z, top + (x - RAMP_X2) * 2, natural + 24, strata);
                }
            }
        }
    }

    /**
     * The bench top: bare bedded rock with gravel drifted against the upper face, moss and grass taking the corners the
     * haulers do not walk, and a broken lip of loose blocks along the west part of the edge.
     */
    private static void bench(SiteShaping shape, long seed) {
        for (int x = -8; x <= RAMP_X2; x++) {
            for (int z = UPPER_Z + 1; z <= FACE_Z - 1; z++) {
                if (shape.ground(x, z) != LIP || !shape.block(x, LIP + 1, z).getType().isAir()) {
                    continue;
                }
                double drift = SiteShaping.noise(seed ^ 0xBE1L, x / 2.6 + 0.4, z / 2.6 + 0.6) + (z <= UPPER_Z + 2 ? 0.25 : 0.0);
                double green = SiteShaping.noise(seed ^ 0x6E1L, x / 3.4 + 0.2, z / 3.4 + 0.9) + (x <= -5 || x >= 7 ? 0.25 : -0.2);
                if (green > 0.78) {
                    shape.set(x, LIP, z, RockWork.hash(seed, x, LIP, z) < 0.6 ? Material.MOSS_BLOCK : Material.GRASS_BLOCK);
                } else if (drift > 0.72) {
                    shape.set(x, LIP, z, Material.GRAVEL);
                } else if (RockWork.hash(seed ^ 0x2L, x, LIP, z) < 0.08) {
                    shape.set(x, LIP, z, Material.COBBLESTONE);
                }
            }
        }
        for (int x = -8; x <= -4; x++) {
            if (RockWork.hash(seed ^ 0x11L, x, 0, 0) < 0.45) {
                int z = FACE_Z - (RockWork.hash(seed ^ 0x12L, x, 0, 0) < 0.5 ? 0 : 1);
                if (shape.ground(x, z) <= LIP && shape.block(x, shape.ground(x, z) + 1, z).getType().isAir()) {
                    shape.set(x, shape.ground(x, z) + 1, z, RockWork.hash(seed, x, 9, z) < 0.5 ? Material.COBBLESTONE : Material.ANDESITE);
                }
            }
        }
    }

    /**
     * The pit floor and the two other standing places: an organic pad around each viewpoint core with bare rock for its
     * cover, blended out to the natural floor, never into the faces, the ramp or the hut lot.
     */
    private static void floors(SiteShaping shape, Nature nature, DemoSite site, long seed) {
        Nature.Cover rock = (x, z, depth, worn) -> {
            if (depth > 0) {
                return Material.STONE.createBlockData();
            }
            double grit = SiteShaping.noise(seed ^ 0xF100L, x / 3.1 + 0.3, z / 3.1 + 0.8);
            double pick = RockWork.hash(seed, x, -1, z);
            if (grit > 0.68) {
                return (pick < 0.7 ? Material.GRAVEL : Material.COBBLESTONE).createBlockData();
            }
            if (grit < 0.3) {
                return (pick < 0.6 ? Material.ANDESITE : pick < 0.85 ? Material.TUFF : Material.GRAVEL).createBlockData();
            }
            return (pick < 0.12 ? Material.COBBLESTONE : pick < 0.22 ? Material.TUFF : pick < 0.34 ? Material.ANDESITE
                    : pick < 0.38 ? Material.GRAVEL : Material.STONE).createBlockData();
        };
        for (DemoSite.Pad pad : site.pads()) {
            if (pad.y() == LIP + 1) {
                continue;
            }
            nature.pad(pad.rect(), pad.y(), pad.clear(), 6, rock, 0.5,
                    (x, z) -> z > FACE_Z + 1 && !(x >= RAMP_X1 - 1 && z <= 4) && !HUT_LOT.grow(2).contains(x, z));
        }
    }

    /**
     * The haul track: from the foot of the face across the pit to the ramp, and down the pit to the south end, worn as
     * trodden grit (gravel, cobble where carts dropped spoil) on the rock and up the ramp.
     */
    private static void haul(SiteShaping shape, long seed) {
        List<List<SiteShaping.Point>> tracks = List.of(
                List.of(new SiteShaping.Point(-2, -1), new SiteShaping.Point(3, 2), new SiteShaping.Point(RAMP_X1 + 1, 3),
                        new SiteShaping.Point(RAMP_X1 + 1, -6)),
                List.of(new SiteShaping.Point(3, 2), new SiteShaping.Point(1, 11), new SiteShaping.Point(4, 20), new SiteShaping.Point(9, 27)));
        int index = 0;
        for (List<SiteShaping.Point> waypoints : tracks) {
            long trackSeed = seed ^ (0x7A11L + index++);
            List<SiteShaping.Point> spine = NaturalPlan.meander(waypoints, 1.6, 8.0, trackSeed);
            double length = spine.size();
            for (int x = -12; x <= 18; x++) {
                for (int z = -8; z <= 30; z++) {
                    int nearest = -1;
                    double best = Double.MAX_VALUE;
                    for (int at = 0; at < spine.size(); at++) {
                        double distance = Math.hypot(spine.get(at).x() - x, spine.get(at).z() - z);
                        if (distance < best) {
                            best = distance;
                            nearest = at;
                        }
                    }
                    double wear = NaturalPlan.pathWear(best, 1.3, nearest, length, 4.0)
                            * (0.7 + 0.6 * SiteShaping.noise(trackSeed, x / 2.4 + 0.5, z / 2.4 + 0.5));
                    if (wear < 0.35) {
                        continue;
                    }
                    int ground = shape.ground(x, z);
                    Material top = shape.block(x, ground, z).getType();
                    if (!shape.block(x, ground + 1, z).getType().isAir() && !SiteShaping.vegetation(shape.block(x, ground + 1, z).getType())) {
                        continue;
                    }
                    if (!RockWork.ROCK.contains(top) && top != Material.GRAVEL && top != Material.GRASS_BLOCK && top != Material.DIRT) {
                        continue;
                    }
                    double pick = RockWork.hash(seed ^ 0x3AL, x, ground, z);
                    Material worn = wear > 0.7 ? (pick < 0.65 ? Material.GRAVEL : pick < 0.85 ? Material.COBBLESTONE : Material.ANDESITE)
                            : pick < 0.3 ? Material.GRAVEL : top;
                    shape.set(x, ground, z, worn);
                    if (SiteShaping.vegetation(shape.block(x, ground + 1, z).getType())) {
                        shape.set(x, ground + 1, z, Material.AIR);
                    }
                }
            }
        }
    }

    /**
     * Rubble: talus heaped at the foot of both faces where nobody stands (the face wings, never the notch, the pads or
     * the camera bands), and a spoil heap of cobble and gravel at the south-east of the pit.
     */
    private void rubble(SiteShaping shape, long seed, NaturalPlan.Face lowerFace, RockWork.FrontLimit lowerLimit, NaturalPlan.Face upperFace,
            RockWork.FrontLimit upperLimit) {
        DemoSite site = shape.site();
        foot(shape, seed, lowerFace, lowerLimit, site, new int[] {-8, -7, 7});
        foot(shape, seed ^ 0x2L, upperFace, upperLimit, site, new int[] {-4, 6, 7, 8, 9, 10});
        int cx = 12;
        int cz = 18;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double reach = Math.hypot(dx, dz * 1.3) + RockWork.hash(seed, cx + dx, 5, cz + dz) * 0.9;
                if (reach > 3.1 || blocked(site, cx + dx, cz + dz)) {
                    continue;
                }
                RockWork.rubble(shape, seed ^ 0x5L, cx + dx, cz + dz, reach < 1.3 ? 2 : 1, RUBBLE);
            }
        }
    }

    private static void foot(SiteShaping shape, long seed, NaturalPlan.Face face, RockWork.FrontLimit limit, DemoSite site, int[] columns) {
        for (int x : columns) {
            int footFront = RockWork.front(face, limit, x, face.y1());
            for (int distance = 1; distance <= 3; distance++) {
                int height = NaturalPlan.talus(seed, x, distance);
                int z = footFront + distance;
                if (height <= 0 || blocked(site, x, z)) {
                    continue;
                }
                RockWork.rubble(shape, seed, x, z, Math.min(height, 2), RUBBLE);
            }
        }
    }

    /** A column that must stay open: a pad core, a camera band, the ramp or the haul track's end at the face. */
    private static boolean blocked(DemoSite site, int x, int z) {
        for (DemoSite.Pad pad : site.pads()) {
            if (pad.rect().grow(1).contains(x, z)) {
                return true;
            }
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            if (band.rect().grow(1).contains(x, z)) {
                return true;
            }
        }
        return x >= RAMP_X1 && x <= RAMP_X2 && z >= -7 && z <= 3;
    }

    /**
     * Weather on the rock the sets never touch: mossy cobble and moss where the top rows of the faces meet soil, vines
     * hanging from the upper face's top edge at its ends, and cobble loosened in the lowest rows of the face wings.
     */
    private static void weather(SiteShaping shape, long seed, NaturalPlan.Face upperFace, RockWork.FrontLimit upperLimit) {
        for (int x = BENCH_WEST; x <= 10; x++) {
            boolean wing = x <= -1 || x >= 5;
            int top = Math.min(upperFace.y2(), upperTop(seed, x));
            int front = RockWork.front(upperFace, upperLimit, x, top);
            for (int y = top - 1; y <= top; y++) {
                int fy = RockWork.front(upperFace, upperLimit, x, y);
                if (RockWork.hash(seed ^ 0x40L, x, y, fy) < (wing ? 0.45 : 0.2)) {
                    shape.set(x, y, fy, RockWork.hash(seed ^ 0x41L, x, y, fy) < 0.5 ? Material.MOSSY_COBBLESTONE : Material.MOSS_BLOCK);
                }
            }
            if (wing && RockWork.hash(seed ^ 0x42L, x, top, 0) < 0.4 && shape.block(x, top, front + 1).getType().isAir()) {
                int length = 1 + (int) (RockWork.hash(seed ^ 0x43L, x, top, 0) * 4);
                for (int y = top; y > top - length && y > LIP + 1; y--) {
                    int fy = RockWork.front(upperFace, upperLimit, x, y);
                    if (fy + 1 != front + 1 || !shape.block(x, y, front + 1).getType().isAir()) {
                        break;
                    }
                    MultipleFacing vine = (MultipleFacing) Material.VINE.createBlockData();
                    vine.setFace(BlockFace.NORTH, true);
                    shape.set(x, y, front + 1, vine);
                }
            }
        }
        for (int y = 0; y <= 1; y++) {
            for (int z = FACE_Z - 1; z <= FACE_Z + 1; z++) {
                if (RockWork.rock(shape.block(-8, y, z).getType()) && shape.block(-8, y, z + 1).getType().isAir()
                        && RockWork.hash(seed ^ 0x44L, -8, y, z) < 0.5) {
                    shape.set(-8, y, z, Material.COBBLESTONE);
                }
            }
        }
    }

    /**
     * The quarrymen's shed on the west shelf by the drop to the lake: the building kit's second ordinal for this site
     * (a spruce lean-to) on a fieldstone base, its door to the pit, a lantern inside, the site's prop cluster by the door
     * and the ground trodden in front of it.
     */
    private static void hut(SiteShaping shape, Nature nature) {
        NaturalPlan.Building plan = NaturalPlan.building(NaturalPlan.ordinal(shape.siteIndex(), 1), HUT_LOT, shape.seed());
        int floor = 0;
        FieldWork.removeTrees(shape, plan.footprint().grow(3), floor - 4, floor + 12);
        shape.clearVegetation(plan.footprint().grow(1), floor - 1, floor + 10, false);
        BuildingKit kit = new BuildingKit(shape);
        DemoSite.Rect walls = kit.build(plan, floor, BlockFace.EAST, BuildingKit.Style.FIELDSTONE);
        int midZ = (walls.z1() + walls.z2()) / 2;
        nature.hangingLantern(walls.x2() - 1, floor + plan.wallHeight() - 2, midZ);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), walls.x2() + 2, walls.z1(), BlockFace.EAST);
        for (int z = midZ - 1; z <= midZ + 2; z++) {
            for (int x = walls.x2() + 1; x <= walls.x2() + 2; x++) {
                int ground = shape.ground(x, z);
                if (shape.block(x, ground + 1, z).getType().isAir() && RockWork.ROCK.contains(shape.block(x, ground, z).getType())
                        && RockWork.hash(shape.seed(), x, 7, z) < 0.6) {
                    shape.set(x, ground, z, Material.COARSE_DIRT);
                }
            }
        }
    }

    /**
     * Green where the ground is soil: hill grass, ferns and the odd flower in drifts on the slopes round the cut, spruce
     * and birch on the east hill and the knob west of the bench, nothing in the pit, on the benches or in the bands.
     */
    private static void green(SiteShaping shape, Nature nature, DemoSite site) {
        SiteShaping.Mask soil = new SiteShaping.Mask(new DemoSite.Rect(-26, -26, 26, 28));
        SiteShaping.Mask groves = new SiteShaping.Mask(new DemoSite.Rect(-26, -26, 26, 28));
        for (int x = -26; x <= 26; x++) {
            for (int z = -26; z <= 28; z++) {
                int ground = shape.ground(x, z);
                Material top = shape.block(x, ground, z).getType();
                boolean grass = top == Material.GRASS_BLOCK || top == Material.PODZOL;
                boolean open = !blocked(site, x, z) && !HUT_LOT.grow(2).contains(x, z);
                soil.put(x, z, grass && open);
                boolean hill = (x >= 12 && z >= -14 && z <= 10) || (x <= -6 && x >= -14 && z <= -6 && z >= -22);
                groves.put(x, z, grass && open && hill && !Tag.LEAVES.isTagged(shape.block(x, ground + 1, z).getType()));
            }
        }
        nature.flora(soil, 0.3, 4.0, HILL_FLORA);
        nature.trees(groves, 7, 5.0, List.of(Nature.Species.SPRUCE, Nature.Species.SPRUCE, Nature.Species.BIRCH, Nature.Species.OAK));
    }

    /**
     * Light a quarry keeps: torches on both faces either side of the worked notch and at the wings, a lamp post at the
     * ramp foot, and lanterns set on barrels where work stops: by the shed, on the bench and at the south end of the pit
     * where the rim viewpoint stands.
     */
    private static void lights(SiteShaping shape, Nature nature, NaturalPlan.Face lowerFace, RockWork.FrontLimit lowerLimit,
            NaturalPlan.Face upperFace, RockWork.FrontLimit upperLimit) {
        for (int x : new int[] {-6, -4, 4, 6}) {
            int y = Math.abs(x) == 4 ? 1 : 2;
            nature.wallTorch(x, y, RockWork.front(lowerFace, lowerLimit, x, y) + 1, BlockFace.SOUTH);
        }
        for (int x : new int[] {-3, 5}) {
            int y = LIP + 3;
            nature.wallTorch(x, y, RockWork.front(upperFace, upperLimit, x, y) + 1, BlockFace.SOUTH);
        }
        nature.lampPost(RAMP_X2 + 1, 4, Material.SPRUCE_FENCE, true);
        barrelLantern(shape, -7, 0, 1);
        barrelLantern(shape, -4, -7, 1);
        barrelLantern(shape, -7, 17, 2);
    }

    /** A lantern standing on top of {@code height} barrels on the ground at (x, z). */
    private static void barrelLantern(SiteShaping shape, int x, int z, int height) {
        int ground = shape.ground(x, z);
        for (int y = ground + 1; y <= ground + height; y++) {
            shape.set(x, y, z, Material.BARREL);
        }
        shape.set(x, ground + height + 1, z, Material.LANTERN);
    }

    /**
     * The cart track: a rail laid up the haul ramp from the pit to the bench, sloped where the ramp climbs, with a short
     * run onto the pit floor at its foot.
     */
    private static void rails(SiteShaping shape) {
        int x = RAMP_X1 + 1;
        for (int z = -7; z <= 3; z++) {
            int ground = shape.ground(x, z);
            if (!shape.block(x, ground + 1, z).getType().isAir() && !SiteShaping.vegetation(shape.block(x, ground + 1, z).getType())) {
                continue;
            }
            Rail rail = (Rail) Material.RAIL.createBlockData();
            int north = shape.ground(x, z - 1);
            rail.setShape(north > ground ? Rail.Shape.ASCENDING_NORTH : Rail.Shape.NORTH_SOUTH);
            shape.set(x, ground + 1, z, rail);
        }
    }

    /**
     * The pit floor round the standing places, worked but not swept: low spoil heaps, a few boulders split off the face,
     * a sump of rainwater in the natural hollow at the south-east, gravel drifts, and moss and grass taking the margins
     * where the floor meets the hill. Pads, bands, the ramp, the shed lot and the track stay clear.
     */
    private static void relief(SiteShaping shape, long seed, DemoSite site) {
        for (int[] heap : new int[][] {{-9, 11, 2}, {6, 23, 2}, {-2, 22, 1}}) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int x = heap[0] + dx;
                    int z = heap[1] + dz;
                    double reach = Math.hypot(dx * 1.2, dz) + RockWork.hash(seed ^ 0x4EA1L, x, 0, z) * 0.8;
                    if (reach > 2.2 || blocked(site, x, z) || HUT_LOT.grow(2).contains(x, z)) {
                        continue;
                    }
                    RockWork.rubble(shape, seed ^ 0x4EA2L, x, z, reach < 1.0 ? heap[2] : 1, RUBBLE);
                }
            }
        }
        for (int x = 7; x <= 11; x++) {
            for (int z = 15; z <= 20; z++) {
                int ground = shape.ground(x, z);
                for (int y = ground + 1; y <= -3 && ground <= -4; y++) {
                    shape.set(x, y, z, Material.WATER);
                }
            }
        }
        for (int x = -12; x <= 14; x++) {
            for (int z = -1; z <= 26; z++) {
                if (blocked(site, x, z) || HUT_LOT.grow(2).contains(x, z)) {
                    continue;
                }
                int ground = shape.ground(x, z);
                Material top = shape.block(x, ground, z).getType();
                if (!shape.block(x, ground + 1, z).getType().isAir() || !RockWork.ROCK.contains(top)) {
                    continue;
                }
                double rock = SiteShaping.noise(seed ^ 0x4EA3L, x / 1.9 + 0.2, z / 1.9 + 0.6);
                double margin = SiteShaping.noise(seed ^ 0x4EA4L, x / 3.0 + 0.5, z / 3.0 + 0.1) + (x <= -8 || x >= 9 || z >= 21 ? 0.3 : -0.3);
                double roll = RockWork.hash(seed ^ 0x4EA5L, x, ground, z);
                if (rock > 0.78 && roll < 0.35) {
                    shape.set(x, ground + 1, z, roll < 0.2 ? Material.ANDESITE : Material.COBBLESTONE);
                } else if (margin > 0.8) {
                    shape.set(x, ground, z, roll < 0.55 ? Material.GRASS_BLOCK : Material.MOSS_BLOCK);
                    if (roll < 0.35) {
                        shape.set(x, ground + 1, z, roll < 0.25 ? Material.SHORT_GRASS : Material.FERN);
                    }
                } else if (rock < 0.2 && roll < 0.6) {
                    shape.set(x, ground, z, Material.GRAVEL);
                }
            }
        }
    }
}
