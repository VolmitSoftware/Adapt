package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.FieldLooks;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Looks of fields, run on the field for as long as it stands. Each reads the field's {@code radius}, {@code height}
 * and {@code shape} and draws the volume from its ability's own material instead of a flat shell.
 */
final class FieldLookCues {
    private static final Rgb EDGE = new Rgb(150, 190, 220);
    private static final Rgb WARD = new Rgb(150, 205, 255);
    private static final Rgb BOND = new Rgb(255, 179, 90);
    private static final Rgb CALM = new Rgb(245, 205, 160);
    private static final Rgb STEAM = new Rgb(232, 234, 238);
    private static final Rgb FROST = new Rgb(200, 235, 255);
    private static final Rgb BREW = new Rgb(130, 90, 200);
    private static final Rgb SHIELD = new Rgb(170, 200, 230);
    /** A clock face lasts 24 ticks and a resting hand 12; one laid every three quarters of that holds steady. */
    private static final int TIME_FACE_BEAT = 18;
    private static final int TIME_HAND_BEAT = 9;
    private static final int TIME_FADE = 18;

    private FieldLookCues() {
    }

    static void register() {
        CueRuntime.register(FieldLooks.EDGE, (CueInstance cue) -> {
            CueKit k = CueKit.of(cue, 1);
            if (k != null) {
                edge(k);
            }
            return true;
        });
        CueSet blocking = new CueSet("blocking");
        blocking.cue("ward_shelter", 1, FieldLookCues::wardShelter);
        CueSet chronos = new CueSet("chronos");
        chronos.cue("time_field", 1, FieldLookCues::timeField);
        chronos.cue("steeped_field", 1, FieldLookCues::steepedField);
        chronos.cue("stopped_air", 1, FieldLookCues::stoppedAir);
        CueSet seaborne = new CueSet("seaborne");
        seaborne.cue("air_dome", 1, FieldLookCues::airDome);
        new CueSet("pickaxe").cue("dry_membrane", 1, FieldLookCues::dryMembrane);
        new CueSet("nether").cue("steam_pool", 1, FieldLookCues::steamPool);
        CueSet stealth = new CueSet("stealth");
        stealth.cue("still_dome", 1, FieldLookCues::stillDome);
        stealth.cue("smoke_field", 1, FieldLookCues::smokeField);
        new CueSet("golemancy").cue("kennel_shell", 1, FieldLookCues::kennelShell);
        CueSet brewing = new CueSet("brewing");
        brewing.cue("brew_cloud", 1, FieldLookCues::brewCloud);
        brewing.cue("updraft_pad", 1, FieldLookCues::updraftPad);
        new CueSet("axes").cue("leaf_curtain", 1, FieldLookCues::leafCurtain);
        new CueSet("excavation").cue("foxhole_dome", 1, FieldLookCues::foxholeDome);
        new CueSet("ranged").cue("dose_pool", 1, FieldLookCues::dosePool);
    }

    static double radius(CueKit k) {
        return Math.max(0.2D, k.number("radius", 1.0D));
    }

    static double height(CueKit k) {
        return Math.max(0.1D, k.number("height", radius(k)));
    }

    /** {@code requested} points for a field of this radius, kept within limits. */
    static int across(CueKit k, double perBlock, int least, int most) {
        return Math.max(least, Math.min(most, (int) Math.round(radius(k) * perBlock)));
    }

    /** A point on the level circle of {@code radius} around the anchor at height {@code y}. */
    static Vec3 rim(CueKit k, double radius, double degrees, double y) {
        double angle = Math.toRadians(degrees);
        return k.at(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    /** A random point on the level disc of {@code radius} around the anchor at height {@code y}. */
    static Vec3 inside(CueKit k, double radius, double y) {
        double distance = radius * Math.sqrt(k.random().nextDouble());
        return rim(k, distance, k.random().nextDouble() * 360.0D, y);
    }

    /** A random point on a sphere of {@code radius} around {@code center}, the upper half only with {@code dome}. */
    static Vec3 shell(CueKit k, Vec3 center, double radius, boolean dome) {
        double vertical = dome ? k.random().nextDouble() : k.random().nextDouble() * 2.0D - 1.0D;
        double across = Math.sqrt(Math.max(0.0D, 1.0D - vertical * vertical));
        double angle = k.random().nextDouble() * Math.PI * 2.0D;
        return center.add(Math.cos(angle) * across * radius, vertical * radius, Math.sin(angle) * across * radius);
    }

    /** Where a field's shell sits: a sphere around its anchor, anything else from its anchor up. */
    static boolean sphere(CueKit k) {
        return "SPHERE".equals(k.args().text("shape", ""));
    }

    /** A field with no look of its own: a sparse ring of its colour round its foot. */
    private static void edge(CueKit k) {
        if (!k.every(8)) {
            return;
        }
        Rgb color = k.color("color", k.color("tint", EDGE));
        double y = sphere(k) ? -radius(k) * 0.5D : 0.05D;
        double reach = sphere(k) ? radius(k) * 0.87D : radius(k);
        k.ring(k.dust(color, 0.6F), k.at(0.0D, y, 0.0D), reach, across(k, 5.0D, 8, 36), 0.0D, 0.0D);
    }

    /** Living Wall's shelter: ward glyphs rise off the ground behind the wall and its crest sparks now and then. */
    private static void wardShelter(CueKit k) {
        Vec3 facing = CueKit.flat(k.vector("facing", k.look()));
        Vec3 ahead = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double radius = radius(k);
        if (k.every(4)) {
            for (int glyph = 0; glyph < k.count(2); glyph++) {
                Vec3 spot = inside(k, radius * 0.8D, 0.05D);
                if (spot.subtract(k.anchor()).dot(ahead) < 1.0D) {
                    k.point(k.brush("ward_glyph").tint(WARD), spot, Vec3.ZERO);
                }
            }
        }
        if (k.every(20)) {
            k.arc(k.brush("guard_spark").tint(WARD), k.at(0.0D, Math.min(2.6D, height(k)), 0.0D), ahead, radius * 0.8D,
                    70.0D, across(k, 3.0D, 5, 14), 0.0D, 0.0D);
        }
    }

    /**
     * A time field over a block: a clock face lies level over it. At {@code factor} 0 its hand stands still and only a
     * short hand creeps round as the {@code ticks} run down; otherwise the hand sweeps at the field's factor and sand
     * falls as fast as time runs. The face fades in when the field opens and out as it closes.
     */
    static void timeField(CueKit k) {
        double radius = Math.min(1.2D, radius(k));
        Vec3 face = k.at(0.0D, sphere(k) ? radius * 0.75D : Math.min(height(k), 1.0D), 0.0D);
        double factor = k.number("factor", 1.0D);
        int ticks = k.integer("ticks", 0);
        if (ticks > 0 && k.age() > ticks - TIME_FADE) {
            return;
        }
        if (k.age() % TIME_FACE_BEAT == 0) {
            k.lay(k.brush(ChronosStateCues.DIAL, "minecraft:enchant"), face, Vec3.UP);
        }
        if (factor <= 0.0D) {
            if (k.age() % TIME_HAND_BEAT == 0) {
                ChronosStateCues.hand(k, k.brush(ChronosStateCues.HAND, "minecraft:end_rod"), face, 0.28D, -60.0D);
                if (ticks > 0) {
                    ChronosStateCues.hand(k, k.brush(ChronosStateCues.HAND_SMALL, "minecraft:end_rod"), face, 0.14D,
                            -90.0D + 360.0D * k.age() / ticks);
                }
            }
            return;
        }
        ChronosStateCues.hand(k, k.brush(ChronosStateCues.SWEEP, "minecraft:end_rod"), face, 0.28D,
                -90.0D + k.age() * 6.0D * Math.min(8.0D, factor));
        if (k.every(Math.max(1, (int) Math.round(6.0D / Math.max(1.0D, factor))))) {
            k.point(k.brush(ChronosArt.SAND), face.add(k.gauss(radius * 0.4D), 0.1D, k.gauss(radius * 0.4D)), Vec3.ZERO);
        }
    }

    /** Steeped Bomb's bubble: two bands of motes in the brew's colour swirl round it inside a slowly turning dashed band. */
    private static void steepedField(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        Vec3 center = sphere(k) ? k.anchor() : k.at(0.0D, radius * 0.5D, 0.0D);
        if (k.every(2)) {
            for (int band = 0; band < 2; band++) {
                double latitude = Math.toRadians(band == 0 ? 25.0D : -25.0D);
                double angle = Math.toRadians(k.age() * (band == 0 ? 9.0D : -9.0D));
                for (int arm = 0; arm < 3; arm++) {
                    double turn = angle + Math.PI * 2.0D * arm / 3.0D;
                    Vec3 spoke = new Vec3(Math.cos(turn) * Math.cos(latitude), Math.sin(latitude), Math.sin(turn) * Math.cos(latitude));
                    Vec3 along = new Vec3(-Math.sin(turn), 0.0D, Math.cos(turn)).multiply(band == 0 ? 0.03D : -0.03D);
                    k.point(k.dust(color, 1.0F), center.add(spoke.multiply(radius)), along);
                }
            }
        }
        if (k.every(4)) {
            ChronosStateCues.band(k, center, Vec3.UP, radius, across(k, 4.0D, 8, 24), k.age() * 2.0D);
        }
    }

    /**
     * Air that holds shots still: a dashed band stands round the bubble and a tilted second band turns slowly through
     * it, at the shield for Shield Bubble.
     */
    private static void stoppedAir(CueKit k) {
        double radius = radius(k);
        Vec3 center = k.flag("shield") ? k.at(0.0D, 1.2D, 0.0D).add(CueKit.flat(k.look()).multiply(0.6D))
                : sphere(k) ? k.at(0.0D, Math.min(1.0D, radius), 0.0D) : k.anchor();
        if (k.every(4)) {
            ChronosStateCues.band(k, center, Vec3.UP, radius, across(k, 5.0D, 8, 30), 0.0D);
            double tilt = Math.toRadians(k.age() * 4.0D);
            ChronosStateCues.band(k, center, new Vec3(Math.sin(tilt), 1.0D, Math.cos(tilt)), radius * 0.9D, across(k, 4.0D, 6, 24), 0.0D);
        }
    }

    /** Diving Bell's air pocket: bubbles bead on its skin and rise, and the skin glints like the inside of a bubble. */
    private static void airDome(CueKit k) {
        double radius = radius(k);
        boolean dome = !sphere(k);
        if (k.every(3)) {
            for (int bubble = 0; bubble < k.count(2); bubble++) {
                k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), shell(k, k.anchor(), radius, dome), Vec3.ZERO);
            }
        }
        if (k.every(10)) {
            for (int glint = 0; glint < k.count(across(k, 2.0D, 3, 10)); glint++) {
                k.point(k.brush("adapt:tide_glint", "minecraft:glow"), shell(k, k.anchor(), radius, dome), Vec3.ZERO);
            }
        }
    }

    /** Dry Bore's membrane: water beads and ripples across the faces of the held cell and drips from its top edge. */
    private static void dryMembrane(CueKit k) {
        double half = radius(k);
        double height = height(k);
        if (k.every(4)) {
            int side = k.random().nextInt(4);
            double along = (k.random().nextDouble() * 2.0D - 1.0D) * half;
            double x = side == 0 ? -half : side == 1 ? half : along;
            double z = side == 2 ? -half : side == 3 ? half : along;
            k.point(k.brush("adapt:tide_glint", "minecraft:glow"), k.at(x, k.random().nextDouble() * height, z), Vec3.ZERO);
        }
        if (k.every(9)) {
            k.point(k.brush("minecraft:dripping_water"), k.at(k.gauss(half * 0.5D), height, k.gauss(half * 0.5D)), Vec3.ZERO);
        }
    }

    /** Steam Walker's pool boiling off: steam lifts from its surface, bubbles break and it sizzles now and then. */
    private static void steamPool(CueKit k) {
        double half = radius(k);
        double surface = Math.min(height(k), 0.9D);
        if (k.every(3)) {
            k.point(k.brush("adapt:gust", "minecraft:cloud"), k.at(k.gauss(half * 0.4D), surface, k.gauss(half * 0.4D)),
                    new Vec3(0.0D, 0.05D, 0.0D));
            k.point(k.dust(STEAM, 1.4F), k.at(k.gauss(half * 0.3D), surface + 0.3D, k.gauss(half * 0.3D)), Vec3.ZERO);
        }
        if (k.every(7)) {
            k.point(k.brush("minecraft:bubble_pop"), k.at(k.gauss(half * 0.3D), surface, k.gauss(half * 0.3D)), Vec3.ZERO);
        }
        if (k.every(40)) {
            k.sound("minecraft:block.fire.extinguish", 0.15D, 1.8D);
        }
    }

    /** Still Shadows' dome: shadow wisps hang motionless on its skin and a faint shade ring marks its foot. */
    private static void stillDome(CueKit k) {
        double radius = radius(k);
        if (k.every(6)) {
            for (int wisp = 0; wisp < k.count(3); wisp++) {
                k.point(k.brush("adapt:umbra_wisp", "minecraft:squid_ink"), shell(k, k.anchor(), radius, true), Vec3.ZERO);
            }
        }
        if (k.every(20)) {
            k.ring(k.brush("adapt:shade", "minecraft:smoke"), k.at(0.0D, 0.1D, 0.0D), radius, across(k, 3.0D, 6, 20), 0.0D, 0.0D);
        }
    }

    /** A smoke volume: shade puffs churn inside it. */
    private static void smokeField(CueKit k) {
        double radius = radius(k);
        if (k.every(2)) {
            Vec3 center = sphere(k) ? k.anchor() : k.at(0.0D, radius * 0.5D, 0.0D);
            k.scatter(k.brush("adapt:shade", "minecraft:smoke").tint(k.color("tint", null)), center, across(k, 1.5D, 2, 8),
                    radius * 0.45D, 0.01D);
        }
    }

    /** Stasis Kennel's shell: frost glints hold still round the frozen pet and a single tick marks the stopped clock. */
    private static void kennelShell(CueKit k) {
        double radius = radius(k);
        Vec3 center = k.at(0.0D, radius * 0.8D, 0.0D);
        if (k.every(6)) {
            k.sphere(k.brush("adapt:ore_glint", "minecraft:wax_off").tint(FROST), center, radius, k.count(8), 0.0D, false);
        }
        if (k.every(20)) {
            k.point(ChronosArt.sprite(k, ChronosArt.TICK), center.add(0.0D, radius + 0.2D, 0.0D), Vec3.ZERO);
        }
    }

    /** A brew cloud: mist in the brew's colour rolls low across it and bubbles break at its floor. */
    private static void brewCloud(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        if (k.every(2)) {
            for (int puff = 0; puff < k.count(across(k, 1.2D, 1, 6)); puff++) {
                Vec3 spot = inside(k, radius, 0.1D + k.random().nextDouble() * 0.5D);
                Vec3 swirl = CueKit.side(spot.subtract(k.anchor())).multiply(0.02D);
                k.point(k.dust(color, 1.6F), spot, swirl.add(0.0D, 0.01D, 0.0D));
            }
        }
        if (k.every(6)) {
            k.point(k.brush("adapt:brewing/bubble_pop", "minecraft:bubble_pop").tint(color), inside(k, radius * 0.9D, 0.05D), Vec3.ZERO);
        }
    }

    /** Updraft Cloud's launch pad: brew motes spiral up from its rim and a gust column lifts from its middle. */
    private static void updraftPad(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        if (k.every(2)) {
            double spin = k.age() * 14.0D;
            for (int arm = 0; arm < 3; arm++) {
                k.point(k.dust(color, 1.2F), rim(k, radius * 0.8D, spin + arm * 120.0D, 0.1D + (k.age() % 10) * 0.18D), Vec3.ZERO);
            }
        }
        if (k.every(4)) {
            k.point(k.brush("adapt:gust", "minecraft:cloud"), inside(k, radius * 0.4D, 0.2D), new Vec3(0.0D, 0.15D, 0.0D));
        }
    }

    /** Leaf Curtain: leaves fall from the top of the ring all round it, a curtain that hides what is inside. */
    private static void leafCurtain(CueKit k) {
        double radius = radius(k);
        double height = height(k);
        Id leaf = k.id("particle", Id.adapt("leaf_fall"));
        if (k.every(2)) {
            for (int fall = 0; fall < k.count(across(k, 1.5D, 2, 10)); fall++) {
                Vec3 spot = rim(k, radius + k.gauss(0.15D), k.random().nextDouble() * 360.0D, height * (0.6D + 0.4D * k.random().nextDouble()));
                k.point(k.brush(leaf, Id.minecraft("cherry_leaves")), spot, Vec3.ZERO);
            }
        }
    }

    /** Shield Foxhole's dome: a faint cap of glints in the shield's colour over the shaft mouth. */
    private static void foxholeDome(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("tint", SHIELD);
        if (k.every(8)) {
            for (int glint = 0; glint < k.count(across(k, 6.0D, 6, 14)); glint++) {
                k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(color), shell(k, k.anchor(), radius, true), Vec3.ZERO);
            }
        }
    }

    /** Potion Doses' pool: ripples spread on its surface and fumes of the dose lift from it. */
    private static void dosePool(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        if (k.every(5)) {
            k.point(k.brush("adapt:ranged/splash_ring", "minecraft:splash").tint(color), inside(k, radius * 0.9D, 0.05D), Vec3.ZERO);
        }
        if (k.every(3)) {
            k.point(k.dust(color, 1.1F), inside(k, radius, 0.15D + k.random().nextDouble() * 0.3D), Vec3.ZERO);
        }
    }

    /** Pack Leader Aura and Alpha: paw prints walk round the ring and a faint bond line marks its edge. */
    static void aura(CueKit k) {
        double radius = radius(k);
        if (k.every(6)) {
            int step = k.age() / 6;
            double degrees = step * 11.0D;
            double side = step % 2 == 0 ? 0.12D : -0.12D;
            k.point(k.brush("paw").tint(BOND), rim(k, radius + side, degrees, 0.05D), Vec3.ZERO);
        }
        if (k.every(20)) {
            k.ring(k.dust(BOND, 0.5F), k.at(0.0D, 0.05D, 0.0D), radius, across(k, 4.0D, 8, 32), 0.0D, 0.0D);
        }
    }

    /** Shared Stillness: a ring round the calmed pack that swells and settles on a slow breath. */
    static void breath(CueKit k) {
        double radius = radius(k);
        if (k.every(4)) {
            double breath = Math.sin(Math.PI * 2.0D * k.age() / 60.0D);
            k.ring(k.dust(CALM, 0.7F), k.at(0.0D, 0.1D, 0.0D), radius * (0.8D + 0.12D * breath), across(k, 5.0D, 10, 36), 0.0D,
                    breath > 0.0D ? 0.01D : 0.0D);
        }
    }
}
