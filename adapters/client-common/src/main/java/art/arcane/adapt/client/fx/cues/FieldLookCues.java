package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.FieldLooks;
import art.arcane.adapt.client.world.WorldMeshes;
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
    private static final Id VEIL = Shells.texture("veil");
    private static final Id RIPPLE = Shells.texture("ripple");
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final int STILL_AIR = 0xAAD0FF;
    private static final int AIR_SKIN = 0x8FE6F0;
    private static final int SHADOW = 0x2A2144;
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

    /** A field with no look of its own: a thin ring of its colour round its foot. */
    private static void edge(CueKit k) {
        Rgb color = k.color("color", k.color("tint", EDGE));
        double y = sphere(k) ? -radius(k) * 0.5D : 0.05D;
        double reach = sphere(k) ? radius(k) * 0.87D : radius(k);
        k.mesh(0, Shells.ring(EDGE_RING, k.at(0.0D, y, 0.0D), reach).tint(color.packed()).alpha(0.85D * rise(k)));
    }

    /** How far a look has faded in, 0 to 1 over its first 12 ticks. */
    static double rise(CueKit k) {
        return Shells.ease((k.age() + 1.0D) / 12.0D);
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
        double crest = Math.min(2.6D, height(k));
        GearMeshes.wall(k, 0, GearMeshes.WARD, WARD.packed(), k.anchor(), ahead, radius * 0.8D, 70.0D, 0.0D, crest * rise(k), 0.45D * rise(k),
                -k.age() * 0.01D);
        GearMeshes.wall(k, 1, GearMeshes.STRAND, WARD.packed(), k.at(0.0D, crest * rise(k) - 0.06D, 0.0D), ahead, radius * 0.8D, 70.0D, 0.0D, 0.08D,
                0.8D * rise(k), 0.0D);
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
        ChronosArt.clock(k, factor <= 0.0D ? 40 : Math.max(5, (int) Math.round(20.0D / Math.min(4.0D, Math.max(0.5D, factor)))), 0.2D);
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

    /** Steeped Bomb's bubble: two skins in the brew's colour turn against each other. */
    private static void steepedField(CueKit k) {
        double radius = radius(k);
        int color = k.color("color", BREW).packed();
        Vec3 center = sphere(k) ? k.anchor() : k.at(0.0D, radius * 0.5D, 0.0D);
        double rise = rise(k);
        k.mesh(0, Shells.sphere(VEIL, center, radius).scroll(k.age() * 0.006D, 0.0D).tint(color).alpha(0.8D * rise));
        k.mesh(1, Shells.sphere(VEIL, center, radius * 0.93D).scroll(-k.age() * 0.004D, 0.4D).tint(color).alpha(0.5D * rise));
        ChronosArt.clock(k, 20, 0.2D);
    }

    /**
     * Air that holds shots still: a still glassy bubble with a hoop round its middle and a leaning second hoop that
     * turns slowly through it, at the shield for Shield Bubble.
     */
    private static void stoppedAir(CueKit k) {
        double radius = radius(k);
        Vec3 center = k.flag("shield") ? k.at(0.0D, 1.2D, 0.0D).add(CueKit.flat(k.look()).multiply(0.6D))
                : sphere(k) ? k.at(0.0D, Math.min(1.0D, radius), 0.0D) : k.anchor();
        double rise = rise(k);
        double tilt = Math.toRadians(k.age() * 1.0D);
        k.mesh(0, Shells.sphere(VEIL, center, radius).tint(STILL_AIR).alpha(0.7D * rise));
        k.mesh(1, Shells.hoop(EDGE_RING, center, radius * 1.01D).tint(STILL_AIR).alpha(0.9D * rise));
        k.mesh(2, Shells.hoop(EDGE_RING, center, radius * 0.96D).axis(new Vec3(Math.sin(tilt), 1.0D, Math.cos(tilt)))
                .tint(STILL_AIR).alpha(0.75D * rise));
        ChronosArt.clock(k, 30, 0.16D);
    }

    /** Diving Bell's air pocket: a skin of rippling light like the inside of a bubble, a bead of air rising off it now and then. */
    private static void airDome(CueKit k) {
        double radius = radius(k);
        boolean dome = !sphere(k);
        WorldMeshes.Mesh skin = dome ? Shells.dome(RIPPLE, k.anchor(), radius) : Shells.sphere(RIPPLE, k.anchor(), radius);
        k.mesh(0, skin.scroll(k.age() * 0.0015D, -k.age() * 0.0025D).tint(AIR_SKIN).alpha(0.7D * rise(k)));
        if (k.every(9)) {
            k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), shell(k, k.anchor(), radius, dome), Vec3.ZERO);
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

    /** Still Shadows' dome: a still skin of shadow over a dark ring at its foot, a wisp hanging on it now and then. */
    private static void stillDome(CueKit k) {
        double radius = radius(k);
        double rise = rise(k);
        k.mesh(0, Shells.dome(VEIL, k.anchor(), radius).tint(SHADOW).alpha(0.85D * rise));
        k.mesh(1, Shells.ring(EDGE_RING, k.at(0.0D, 0.06D, 0.0D), radius).tint(SHADOW).alpha(rise));
        if (k.every(14)) {
            k.point(k.brush("adapt:umbra_wisp", "minecraft:squid_ink"), shell(k, k.anchor(), radius, true), Vec3.ZERO);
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

    /** Stasis Kennel's shell: a still skin of frost round the frozen pet and a single tick marking the stopped clock. */
    private static void kennelShell(CueKit k) {
        double radius = radius(k);
        Vec3 center = k.at(0.0D, radius * 0.8D, 0.0D);
        k.mesh(0, Shells.sphere(VEIL, center, radius).tint(FROST.packed()).alpha(0.8D * rise(k)));
        if (k.every(20)) {
            k.point(ChronosArt.sprite(k, ChronosArt.TICK), center.add(0.0D, radius + 0.2D, 0.0D), Vec3.ZERO);
        }
    }

    /** A brew cloud: mist in the brew's colour rolls low across it and bubbles break at its floor. */
    private static void brewCloud(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        k.mesh(0, Shells.dome(VEIL, k.anchor(), radius).tint(color.packed()).turn(k.age() * 0.01D).alpha(0.7D * rise(k)));
        GearMeshes.swirl(k, 1, GearMeshes.SWIRL, color.packed(), k.anchor(), Vec3.UP, radius * 0.7D, Math.min(1.2D, radius * 0.6D), k.age() * 0.03D,
                0.6D * rise(k));
        if (k.every(10)) {
            k.point(k.brush("adapt:brewing/bubble_pop", "minecraft:bubble_pop").tint(color), inside(k, radius * 0.9D, 0.05D), Vec3.ZERO);
        }
    }

    /** Updraft Cloud's launch pad: brew motes spiral up from its rim and a gust column lifts from its middle. */
    private static void updraftPad(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, color.packed(), k.anchor(), Vec3.UP, radius * 0.8D, 1.8D, k.age() * 0.25D, 0.85D * rise(k));
        GearMeshes.swirl(k, 1, GearMeshes.SWIRL, GearMeshes.WHITE, k.at(0.0D, 0.2D, 0.0D), Vec3.UP, radius * 0.5D, 1.4D, k.age() * 0.35D, 0.6D * rise(k));
        k.mesh(2, Shells.ring(EDGE_RING, k.at(0.0D, 0.04D, 0.0D), radius).tint(color.packed()).alpha(0.8D * rise(k)));
        if (k.every(8)) {
            k.point(k.brush("adapt:gust", "minecraft:cloud"), inside(k, radius * 0.4D, 0.2D), new Vec3(0.0D, 0.15D, 0.0D));
        }
    }

    /** Leaf Curtain: leaves fall from the top of the ring all round it, a curtain that hides what is inside. */
    private static void leafCurtain(CueKit k) {
        double radius = radius(k);
        double height = height(k);
        Id leaf = k.id("particle", Id.adapt("leaf_fall"));
        GearMeshes.fence(k, 0, VEIL, 0x7FBF5A, k.anchor(), radius, height, 4.0D, k.age() * 0.003D, 0.7D * rise(k));
        if (k.every(5)) {
            for (int fall = 0; fall < k.count(across(k, 0.5D, 1, 3)); fall++) {
                Vec3 spot = rim(k, radius + k.gauss(0.15D), k.random().nextDouble() * 360.0D, height * (0.6D + 0.4D * k.random().nextDouble()));
                k.point(k.brush(leaf, Id.minecraft("cherry_leaves")), spot, Vec3.ZERO);
            }
        }
    }

    /** Shield Foxhole's dome: a glassy cap in the shield's colour over the shaft mouth. */
    private static void foxholeDome(CueKit k) {
        k.mesh(0, Shells.dome(VEIL, k.anchor(), radius(k)).tint(k.color("tint", SHIELD).packed()).alpha(0.75D * rise(k)));
    }

    /** Potion Doses' pool: ripples spread on its surface and fumes of the dose lift from it. */
    private static void dosePool(CueKit k) {
        double radius = radius(k);
        Rgb color = k.color("color", BREW);
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, k.at(0.0D, 0.03D, 0.0D), 0.0D, radius * (0.4D + 0.6D * rise(k))).segments(32)
                .turn(GearMeshes.lay(k.anchor())).tint(color.packed()).alpha(0.75D));
        k.mesh(1, WorldMeshes.disc(RIPPLE, k.at(0.0D, 0.04D, 0.0D), 0.0D, radius).segments(32).repeat(2.0D).scroll(0.0D, -k.age() * 0.02D)
                .tint(color.packed()).alpha(0.5D * rise(k)));
        if (k.every(8)) {
            k.point(k.brush("adapt:ranged/splash_ring", "minecraft:splash").tint(color), inside(k, radius * 0.9D, 0.05D), Vec3.ZERO);
        }
    }

    /** Pack Leader Aura and Alpha: paw prints walk round a ring in the bond's colour. */
    static void aura(CueKit k) {
        double radius = radius(k);
        if (k.every(6)) {
            int step = k.age() / 6;
            double degrees = step * 11.0D;
            double side = step % 2 == 0 ? 0.12D : -0.12D;
            k.point(k.brush("paw").tint(BOND), rim(k, radius + side, degrees, 0.05D), Vec3.ZERO);
        }
        k.mesh(0, Shells.ring(EDGE_RING, k.at(0.0D, 0.05D, 0.0D), radius).tint(BOND.packed()).alpha(0.6D * rise(k)));
    }

    /** Shared Stillness: a ring round the calmed pack that swells and settles on a slow breath. */
    static void breath(CueKit k) {
        double radius = radius(k);
        double breath = Math.sin(Math.PI * 2.0D * k.age() / 60.0D);
        k.mesh(0, Shells.ring(EDGE_RING, k.at(0.0D, 0.1D, 0.0D), radius * (0.8D + 0.12D * breath)).tint(CALM.packed())
                .alpha((0.7D + 0.2D * breath) * rise(k)));
    }
}
