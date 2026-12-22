package art.arcane.adapt.gameplay.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The planners behind {@link Nature}: outlines, relief, wear, meanders, clumped scatter, rock profiles, building and prop
 * choices. They touch no world, take every random choice from a seed, and are unit tested. Coordinates are
 * anchor-relative like the site file.
 */
public final class NaturalPlan {
    /** Wood kinds a building can be made of. */
    public static final int WOODS = 8;
    /** Roof shapes a building can have. */
    public static final int ROOFS = 6;
    /** Distinct (wood, roof) pairs: the most buildings that can stand in one world without two sharing both. */
    public static final int BUILDINGS = WOODS * ROOFS;
    /** Prop cluster bases and companions; their pairs are the most clusters without a repeat. */
    public static final int PROP_BASES = 8;
    public static final int PROP_COMPANIONS = 7;
    public static final int CLUSTERS = PROP_BASES * PROP_COMPANIONS;
    /** Buildings and prop clusters each site may take from its ordinal range. */
    public static final int PER_SITE = 2;

    private NaturalPlan() {
    }

    // ---- pads ----

    /** Euclidean distance from a column to the core rect, 0 inside. */
    public static double coreDistance(DemoSite.Rect core, double x, double z) {
        double dx = Math.max(Math.max(core.x1() - x, x - core.x2()), 0);
        double dz = Math.max(Math.max(core.z1() - z, z - core.z2()), 0);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * The blend position of a column around a pad: 0 on the flat core, 1 at and beyond the pad's organic outline. The
     * outline sits between 35% and 100% of {@code reach} from the core, along a smooth seeded wave about 9 columns long,
     * so the levelled ground spills out in lobes instead of following the rect.
     */
    public static double blend(DemoSite.Rect core, int x, int z, int reach, long seed) {
        double distance = coreDistance(core, x, z);
        if (distance <= 0) {
            return 0.0;
        }
        if (reach <= 0) {
            return 1.0;
        }
        double radius = reach * (0.35 + 0.65 * SiteShaping.noise(seed ^ 0x51A7E0L, x / 9.0 + 0.31, z / 9.0 + 0.77));
        return Math.min(1.0, distance / Math.max(1.0, radius));
    }

    /** The columns a pad of this core and reach touches: the core and every column with a blend under 1. */
    public static SiteShaping.Mask outline(DemoSite.Rect core, int reach, long seed) {
        DemoSite.Rect bounds = core.grow(Math.max(0, reach));
        SiteShaping.Mask mask = new SiteShaping.Mask(bounds);
        for (int x = bounds.x1(); x <= bounds.x2(); x++) {
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                mask.put(x, z, blend(core, x, z, reach, seed) < 1.0);
            }
        }
        return mask;
    }

    /**
     * Micro-relief outside a flat core: -1, 0 or +1 in soft mounds and hollows about six columns across (one octave of
     * smooth noise, so no single-column bumps), scaled by {@code amplitude} (0 gives none) and faded in over the first
     * three columns past the core, so the core edge never gets a step.
     */
    public static int relief(long seed, DemoSite.Rect core, int x, int z, double amplitude) {
        double distance = coreDistance(core, x, z);
        if (distance <= 0 || amplitude <= 0) {
            return 0;
        }
        double field = SiteShaping.noise(seed ^ 0x2E1AL, x / 6.3 + 0.13, z / 6.3 + 0.59);
        double value = (field - 0.5) * 3.2 * amplitude * Math.min(1.0, distance / 3.0);
        return (int) Math.max(-1, Math.min(1, Math.round(value)));
    }

    /** The top block of a pad column: the core height inside, the natural ground at the outline, eased between. */
    public static int padHeight(int natural, int core, double blend, int relief) {
        if (blend <= 0) {
            return core;
        }
        if (blend >= 1) {
            return natural;
        }
        double eased = blend * blend * (3 - 2 * blend);
        return (int) Math.round(core + (natural - core) * eased) + relief;
    }

    /**
     * How worn a column is: 0 untouched, 1 light (coarse ground), 2 heavy (bare ground). {@code share} is roughly the worn
     * part of the area; the patches are warped noise blobs so no lattice line shows.
     */
    public static int worn(long seed, int x, int z, double share) {
        if (share <= 0) {
            return 0;
        }
        double warpX = (SiteShaping.noise(seed ^ 0x3C6EF372FE94F82BL, x / 7.0 + 0.37, z / 7.0 + 0.61) - 0.5) * 3.0;
        double warpZ = (SiteShaping.noise(seed ^ 0x1F83D9ABFB41BD6BL, x / 7.0 + 0.83, z / 7.0 + 0.19) - 0.5) * 3.0;
        double patch = SiteShaping.noise(seed, (x + warpX) / 5.0 + 0.43, (z + warpZ) / 5.0 + 0.71) * 0.8
                + SiteShaping.noise(seed ^ 0x6A09E667F3BCC909L, x / 1.7 + 0.29, z / 1.7 + 0.53) * 0.2;
        double threshold = 0.25 + share * 0.55;
        if (patch >= threshold) {
            return 0;
        }
        return patch < threshold * 0.45 ? 2 : 1;
    }

    // ---- paths ----

    /**
     * A meandering spine through the waypoints, one point per column step: each leg bends sideways along a seeded wave
     * of about {@code wavelength} columns, at most {@code amplitude} columns off the straight line, and returns to it at
     * every waypoint. Consecutive points are distinct and touch (8-connected).
     */
    public static List<SiteShaping.Point> meander(List<SiteShaping.Point> waypoints, double amplitude, double wavelength, long seed) {
        List<SiteShaping.Point> spine = new ArrayList<>();
        for (int leg = 0; leg + 1 < waypoints.size(); leg++) {
            SiteShaping.Point from = waypoints.get(leg);
            SiteShaping.Point to = waypoints.get(leg + 1);
            double dx = to.x() - from.x();
            double dz = to.z() - from.z();
            double length = Math.hypot(dx, dz);
            int steps = Math.max(1, (int) Math.ceil(length * 2));
            double normalX = length == 0 ? 0 : -dz / length;
            double normalZ = length == 0 ? 0 : dx / length;
            for (int step = 0; step <= steps; step++) {
                double t = step / (double) steps;
                double along = t * length;
                double wave = (SiteShaping.noise(seed + leg, along / Math.max(1.0, wavelength) + 0.5, 0.37) - 0.5) * 2.0;
                double offset = wave * amplitude * Math.sin(Math.PI * t);
                int x = (int) Math.round(from.x() + dx * t + normalX * offset);
                int z = (int) Math.round(from.z() + dz * t + normalZ * offset);
                append(spine, new SiteShaping.Point(x, z));
            }
        }
        if (spine.isEmpty() && waypoints.size() == 1) {
            spine.add(waypoints.getFirst());
        }
        return spine;
    }

    private static void append(List<SiteShaping.Point> spine, SiteShaping.Point point) {
        if (spine.isEmpty()) {
            spine.add(point);
            return;
        }
        SiteShaping.Point last = spine.getLast();
        while (Math.abs(point.x() - last.x()) > 1 || Math.abs(point.z() - last.z()) > 1) {
            last = new SiteShaping.Point(last.x() + Integer.signum(point.x() - last.x()), last.z() + Integer.signum(point.z() - last.z()));
            spine.add(last);
        }
        if (!point.equals(last)) {
            spine.add(point);
        }
    }

    /**
     * Wear of a path column, 0 to 1: full on the spine, falling off across the half width and fading over {@code fade}
     * columns at each open end, so a path thins out instead of stopping at a line.
     */
    public static double pathWear(double across, double halfWidth, double along, double length, double fade) {
        if (across > halfWidth + 1.0) {
            return 0.0;
        }
        double side = across <= halfWidth * 0.5 ? 1.0 : Math.max(0.0, 1.0 - (across - halfWidth * 0.5) / (halfWidth * 0.5 + 1.0));
        double end = fade <= 0 ? 1.0 : Math.min(1.0, Math.min(along, length - along) / fade);
        return side * Math.max(0.0, end);
    }

    /**
     * Wear around a trodden spot, 0 to 1: full within a third of {@code radius}, easing to nothing at {@code radius}, so
     * the bare ground is a worn heart with a ragged fringe and not a stamped disc.
     */
    public static double trampleWear(double distance, double radius) {
        if (radius <= 0 || distance >= radius) {
            return 0.0;
        }
        double heart = radius / 3.0;
        if (distance <= heart) {
            return 1.0;
        }
        double t = (distance - heart) / (radius - heart);
        double eased = t * t * (3 - 2 * t);
        return 1.0 - eased;
    }

    // ---- lights ----

    /**
     * Where a lamp beside a viewpoint start goes: {@code distance} columns from the start on the side away from the mean
     * centre of its camera bands, then {@code side} columns to the right of that line, so the band cameras see it behind
     * the actor and never between them and the actor. With no bands it stands behind the actor's default facing (+z).
     */
    public static SiteShaping.Point lampSpot(int x, int z, List<DemoSite.Rect> bands, double distance, double side) {
        double awayX = 0.0;
        double awayZ = 1.0;
        if (!bands.isEmpty()) {
            double cx = 0.0;
            double cz = 0.0;
            for (DemoSite.Rect band : bands) {
                cx += (band.x1() + band.x2() + 1) / 2.0;
                cz += (band.z1() + band.z2() + 1) / 2.0;
            }
            double dx = cx / bands.size() - (x + 0.5);
            double dz = cz / bands.size() - (z + 0.5);
            double length = Math.hypot(dx, dz);
            if (length > 0) {
                awayX = -dx / length;
                awayZ = -dz / length;
            }
        }
        return new SiteShaping.Point(x + (int) Math.round(awayX * distance - awayZ * side), z + (int) Math.round(awayZ * distance + awayX * side));
    }

    // ---- scatter ----

    /**
     * Columns of the area for plants: each column is taken when a clump field (noise over x and z only, about
     * {@code clump} columns across, never the terrain height) plus a per-column hash beats {@code 1 - density}, so plants
     * gather in drifts and leave open gaps that ignore the contours.
     */
    public static List<SiteShaping.Point> drift(SiteShaping.Mask area, double density, double clump, long seed) {
        List<SiteShaping.Point> chosen = new ArrayList<>();
        if (density <= 0) {
            return chosen;
        }
        double scale = Math.max(1.0, clump);
        for (SiteShaping.Point point : area.points()) {
            double field = SiteShaping.noise(seed ^ 0xD81F7L, point.x() / scale + 0.19, point.z() / scale + 0.83);
            double grain = hash(seed, point.x(), point.z());
            double chance = density * (0.15 + 1.7 * field * field);
            if (grain < chance) {
                chosen.add(point);
            }
        }
        return chosen;
    }

    /**
     * Tree spots: dart throwing like {@link SiteShaping#scatter} but weighted toward groves, so trees stand in loose
     * groups with clearings between instead of on an even grid.
     */
    public static List<SiteShaping.Point> groves(SiteShaping.Mask area, int count, double spacing, long seed) {
        Random random = new Random(seed);
        List<SiteShaping.Point> candidates = area.points();
        List<SiteShaping.Point> chosen = new ArrayList<>();
        if (candidates.isEmpty() || count <= 0) {
            return chosen;
        }
        for (int attempt = 0; attempt < count * 60 && chosen.size() < count; attempt++) {
            SiteShaping.Point candidate = candidates.get(random.nextInt(candidates.size()));
            double field = SiteShaping.noise(seed ^ 0x6B5L, candidate.x() / 11.0 + 0.5, candidate.z() / 11.0 + 0.5);
            if (random.nextDouble() > field * field * 1.6 + 0.08) {
                continue;
            }
            boolean free = true;
            for (SiteShaping.Point other : chosen) {
                if (Math.hypot(other.x() - candidate.x(), other.z() - candidate.z()) < spacing) {
                    free = false;
                    break;
                }
            }
            if (free) {
                chosen.add(candidate);
            }
        }
        return chosen;
    }

    /** A hash of a column in [0, 1). */
    public static double hash(long seed, int x, int z) {
        long mixed = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ 0x2545F4914F6CDD1DL;
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        mixed ^= mixed >>> 31;
        return (mixed >>> 11) * 0x1.0p-53;
    }

    // ---- rock faces ----

    /**
     * A rock face cut into a hill and facing south (+z, toward the viewpoints): x1..x2 wide, y1..y2 high (relative), its
     * mean surface at {@code faceZ}. {@code jitter} is the depth noise in columns, {@code ledges} the share of rows that
     * step out as ledges, {@code overhang} how far the top rows lean out.
     */
    public record Face(int x1, int x2, int y1, int y2, int faceZ, int jitter, double ledges, int overhang, long seed) {
        public int height() {
            return y2 - y1 + 1;
        }
    }

    /**
     * The southmost rock cell of the face at (x, y): the mean face pushed in and out by smooth depth noise, a ledge where
     * the row's ledge noise is high (the step out runs a few columns, not the full width), and the overhang leaning the
     * top quarter out.
     */
    public static int faceZ(Face face, int x, int y) {
        double depth = (SiteShaping.noise(face.seed(), x / 3.1 + 0.27, y / 2.3 + 0.61) - 0.5) * 2.0 * face.jitter();
        int z = face.faceZ() + (int) Math.round(depth);
        double ledge = SiteShaping.noise(face.seed() ^ 0x1ED6EL, x / 6.0 + 0.5, y / 1.0 + 0.5);
        if (y > face.y1() + 1 && y < face.y2() - 1 && ledge > 1.0 - face.ledges()) {
            z += ledge > 1.0 - face.ledges() * 0.4 ? 2 : 1;
        }
        int top = face.y2() - Math.max(1, face.height() / 4);
        if (face.overhang() > 0 && y > top) {
            double lean = (y - top) / (double) (face.y2() - top);
            double width = SiteShaping.noise(face.seed() ^ 0x0E7L, x / 5.0 + 0.5, 0.5);
            z += (int) Math.round(lean * face.overhang() * width * 1.5);
        }
        return z;
    }

    /**
     * The stratum index of a rock cell: horizontal bands about {@code thickness} high that tilt and wobble along x, so
     * mixed stone reads as layers. Indices run 0 to {@code bands - 1}.
     */
    public static int stratum(long seed, int x, int y, int bands, double thickness) {
        double tilt = x * 0.08 + (SiteShaping.noise(seed ^ 0x5E7AL, x / 9.0 + 0.5, 0.5) - 0.5) * 3.0;
        double level = (y + tilt) / Math.max(1.0, thickness);
        return Math.floorMod((int) Math.floor(level), Math.max(1, bands));
    }

    /**
     * Whether a cell lies on the ore seam: a wavy band about {@code thickness} high around {@code seamY} that follows the
     * strata tilt, broken where a coarse noise is low so the ore runs in streaks along the seam.
     */
    public static boolean seam(long seed, int x, int y, double seamY, double thickness) {
        double tilt = x * 0.08 + (SiteShaping.noise(seed ^ 0x5E7AL, x / 9.0 + 0.5, 0.5) - 0.5) * 3.0;
        double centre = seamY - tilt + (SiteShaping.noise(seed ^ 0x5EA3L, x / 4.0 + 0.5, 0.5) - 0.5) * 1.2;
        if (Math.abs(y - centre) > thickness / 2.0) {
            return false;
        }
        return SiteShaping.noise(seed ^ 0x0BEL, x / 2.5 + 0.5, y / 2.5 + 0.5) > 0.38;
    }

    /** Talus height at {@code distance} columns in front of a face: heaped near the foot, thinning out by 4. */
    public static int talus(long seed, int x, int distance) {
        if (distance < 1 || distance > 4) {
            return 0;
        }
        double heap = SiteShaping.noise(seed ^ 0x7A1L, x / 2.7 + 0.5, 0.5);
        double height = heap * 2.6 - (distance - 1) * 0.8;
        return Math.max(0, (int) Math.floor(height));
    }

    // ---- buildings ----

    /** Roof shapes. GABLE_X runs its ridge east-west, GABLE_Z north-south; SHED is a lean-to falling to the front. */
    public enum Roof {
        GABLE_X, GABLE_Z, SHED, HIP, FLAT, STEEP
    }

    /** A building: its footprint inside the lot, wood and roof, wall height and how worn it is (0 to 1). */
    public record Building(DemoSite.Rect footprint, int wood, Roof roof, int wallHeight, double wear) {
    }

    /**
     * The building numbered {@code ordinal} in the world. Ordinals 0 to {@link #BUILDINGS}-1 map one to one onto (wood,
     * roof) pairs, so as long as every site takes its own ordinals ({@link #ordinal}) no two sites share a building. The
     * seed picks the footprint (at least 5 by 5, inside the lot), the wall height and the wear.
     */
    public static Building building(int ordinal, DemoSite.Rect lot, long seed) {
        int index = Math.floorMod(ordinal, BUILDINGS);
        int wood = index % WOODS;
        int roof = (index / WOODS + wood) % ROOFS;
        Random random = new Random(seed ^ ordinal * 0x9E3779B97F4A7C15L);
        int width = lot.width() <= 5 ? lot.width() : 5 + random.nextInt(lot.width() - 4);
        int depth = lot.depth() <= 5 ? lot.depth() : 5 + random.nextInt(lot.depth() - 4);
        int x1 = lot.x1() + (lot.width() == width ? 0 : random.nextInt(lot.width() - width + 1));
        int z1 = lot.z1() + (lot.depth() == depth ? 0 : random.nextInt(lot.depth() - depth + 1));
        int wallHeight = 3 + random.nextInt(2);
        double wear = 0.1 + random.nextDouble() * 0.5;
        return new Building(new DemoSite.Rect(x1, z1, x1 + width - 1, z1 + depth - 1), wood, Roof.values()[roof], wallHeight, wear);
    }

    /** The ordinal of a site's {@code number}th building or prop cluster: sites never share one. */
    public static int ordinal(int siteIndex, int number) {
        if (number < 0 || number >= PER_SITE) {
            throw new IllegalArgumentException("a site has " + PER_SITE + " ordinals, not " + (number + 1));
        }
        return Math.max(0, siteIndex) * PER_SITE + number;
    }

    // ---- props ----

    /** A prop cluster: a base prop and a companion beside it, both indices into Nature's prop tables. */
    public record Cluster(int base, int companion) {
    }

    /** The cluster numbered {@code ordinal}: ordinals 0 to {@link #CLUSTERS}-1 map one to one onto (base, companion). */
    public static Cluster cluster(int ordinal) {
        int index = Math.floorMod(ordinal, CLUSTERS);
        int base = index % PROP_BASES;
        return new Cluster(base, (index / PROP_BASES + base) % PROP_COMPANIONS);
    }
}
