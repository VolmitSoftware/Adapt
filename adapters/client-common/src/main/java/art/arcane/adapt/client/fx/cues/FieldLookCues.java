package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.FieldLooks;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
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
    private static final Id VEIL = Shells.texture("veil");
    private static final Id RIPPLE = Shells.texture("ripple");
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final int STILL_AIR = 0xAAD0FF;
    private static final int AIR_SKIN = 0x8FE6F0;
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
        CueRuntime.register(FieldLooks.VOLUME, (CueInstance cue) -> {
            CueKit k = CueKit.of(cue, 1);
            if (k != null) {
                volumeLook(k);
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
    static void airDome(CueKit k) {
        double radius = radius(k);
        boolean dome = !sphere(k);
        Vec3 viewer = viewer(k);
        if (k.followsSelf() || viewer != null && viewer.distance(k.anchor()) < radius) {
            airDomeInside(k, radius, dome);
            return;
        }
        WorldMeshes.Mesh skin = dome ? Shells.dome(RIPPLE, k.anchor(), radius) : Shells.sphere(RIPPLE, k.anchor(), radius);
        k.mesh(0, skin.scroll(k.age() * 0.0015D, -k.age() * 0.0025D).tint(AIR_SKIN).alpha(0.7D * rise(k)));
        if (k.every(9)) {
            k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"), shell(k, k.anchor(), radius, dome), Vec3.ZERO);
        }
    }

    /**
     * The air pocket seen from inside: no skin across the view, only a thin rim high overhead, a ring low by the floor and
     * now and then a bead of air on the lower half.
     */
    private static void airDomeInside(CueKit k, double radius, boolean dome) {
        double rise = rise(k);
        k.mesh(0, WorldMeshes.band(RIPPLE, k.at(0.0D, radius * 0.87D, 0.0D), radius * 0.5D, -0.02D, 0.02D).segments(32)
                .tint(AIR_SKIN).alpha(0.3D * rise));
        double floor = dome ? 0.05D : -radius * 0.9D;
        double reach = dome ? radius * 0.95D : radius * 0.45D;
        k.mesh(1, WorldMeshes.band(RIPPLE, k.at(0.0D, floor, 0.0D), reach, -0.02D, 0.02D).segments(32).tint(AIR_SKIN)
                .alpha(0.3D * rise));
        if (k.every(9)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            double vertical = dome ? k.random().nextDouble() * 0.4D : -k.random().nextDouble();
            double across = Math.sqrt(Math.max(0.0D, 1.0D - vertical * vertical));
            k.point(k.brush("adapt:bubble_stream", "minecraft:bubble"),
                    k.at(Math.cos(angle) * across * radius, vertical * radius, Math.sin(angle) * across * radius), Vec3.ZERO);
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

    /** Still Shadows settles once at the casting spot. A stationary player leaves no marker. */
    static void stillDome(CueKit k) {
        if (k.at(0) && k.number("alpha", 1D) > 0D) {
            StealthCues.smoke(k, k.at(0, 0.16D, 0), 2);
        }
    }

    /** A field with zero alpha already has a separate smoke screen. */
    static void smokeField(CueKit k) {
        if (k.number("alpha", 1D) > 0D) {
            StealthCues.smokeBody(k);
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

    /** A brew cloud: its held volume in the brew's colour at the shell alpha it was opened with, bubbles breaking inside. */
    static void brewCloud(CueKit k) {
        Rgb color = k.color("color", BREW);
        FieldVolume.Drawn drawn = FieldVolume.of(k).tint(color.packed()).drift(FieldVolume.Drift.CLOUD).draw();
        if (drawn.strength() > 0.0D && k.every(10)) {
            k.point(k.brush("adapt:brewing/bubble_pop", "minecraft:bubble_pop").tint(color), inside(k, radius(k) * 0.9D, 0.05D), Vec3.ZERO);
        }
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

    /**
     * The shared held-area look: a {@link FieldVolume} drawn from the field's own {@code tint} (or {@code color}),
     * {@code alpha} for the shell and {@code drift} ({@code smoke}, {@code cloud}, {@code dust} or {@code none}).
     */
    static void volumeLook(CueKit k) {
        volumeLook(k, viewer(k));
    }

    static void volumeLook(CueKit k, Vec3 viewer) {
        FieldVolume.of(k).draw(viewer);
    }

    /** Where this client's camera is, or null outside a world. */
    static Vec3 viewer(CueKit k) {
        CueKit.Camera camera = k.camera();
        return camera == null ? null : camera.position();
    }

    /**
     * The held space of a field: a low-alpha shell, a soft disc on the ground under it and slow drift inside, fading in
     * over {@link #FADE_IN} ticks and out over the last {@link #FADE_OUT}. A viewer inside the shell, or within
     * {@link #CLEARANCE} of it, sees only the floor and the half of the shell beyond the field's middle, so nothing sits
     * at the eye. Surfaces use this cue's slots from {@link #FIRST_SLOT} up; a look built on it keeps its own below.
     */
    static final class FieldVolume {
        /** How the inside of a field moves: smoke tongues, cloud lumps, stone dust, or nothing. */
        enum Drift {
            NONE, SMOKE, CLOUD, DUST
        }

        static final int FADE_IN = 6;
        static final int FADE_OUT = 10;
        static final int FIRST_SLOT = 200;
        static final double CLEARANCE = 1.0D;
        /** The soft, cloudy texture the shell, floor and lumps use unless a look picks its own. */
        static final Id SOFT = VEIL;
        private static final double GOLDEN = Math.PI * (3.0D - Math.sqrt(5.0D));
        private static final double[] CYLINDER_REACH = {0.0D, 0.72D, 0.95D, 1.0D, 1.0D};
        private static final double[] CYLINDER_RISE = {1.0D, 0.96D, 0.78D, 0.3D, 0.0D};
        private static final double[] CYLINDER_FADES = {0.15D, 0.55D, 1.0D, 1.0D, 0.7D};

        private final CueKit k;
        private Hull shape;
        private double radius;
        private double height;
        private int tint;
        private Id shellTexture = SOFT;
        private double shellAlpha;
        private Id floorTexture = SOFT;
        private Integer floorTint;
        private double floorAlpha;
        private double floorReach = 1.0D;
        private Drift drift;
        private int driftCount = -1;
        private double strength = 1.0D;

        private FieldVolume(CueKit k) {
            this.k = k;
            this.shape = Hull.of(k.args().text("shape", ""));
            this.radius = FieldLookCues.radius(k);
            this.height = FieldLookCues.height(k);
            this.tint = k.color("tint", k.color("color", EDGE)).packed();
            this.shellAlpha = Math.max(0.0D, Math.min(1.0D, k.number("alpha", 0.35D)));
            this.floorAlpha = shellAlpha * 0.85D;
            this.drift = drift(k.args().text("drift", ""));
        }

        /** A volume of the field this cue runs on, sized and shaped by its {@code radius}, {@code height} and {@code shape}. */
        static FieldVolume of(CueKit k) {
            return new FieldVolume(k);
        }

        /** Colour of the shell, the drift and, unless {@link #floor} sets its own, the floor. */
        FieldVolume tint(int rgb) {
            this.tint = rgb & 0xFFFFFF;
            return this;
        }

        FieldVolume shell(Id texture, double alpha) {
            this.shellTexture = texture;
            this.shellAlpha = alpha;
            return this;
        }

        FieldVolume floor(Id texture, double alpha) {
            this.floorTexture = texture;
            this.floorAlpha = alpha;
            return this;
        }

        FieldVolume floor(Id texture, int rgb, double alpha) {
            this.floorTint = rgb & 0xFFFFFF;
            return floor(texture, alpha);
        }

        /** How far the floor disc reaches, as a share of the radius the ground leaves it. */
        FieldVolume floorReach(double share) {
            this.floorReach = Math.max(0.0D, share);
            return this;
        }

        /** A dome standing on the anchor when {@code dome}, else a full sphere centred on it, whatever shape the field sent. */
        FieldVolume dome(boolean dome) {
            this.shape = dome ? Hull.DOME : Hull.SPHERE;
            return this;
        }

        /** Scales the radius the field sent by {@code share}, for a volume that swells into its full size. */
        FieldVolume grow(double share) {
            this.radius = Math.max(0.05D, radius * Math.max(0.0D, share));
            return this;
        }

        /** An upright cylinder {@code blocks} tall, whatever shape and height the field sent. */
        FieldVolume cylinder(double blocks) {
            this.shape = Hull.CYLINDER;
            this.height = Math.max(0.1D, blocks);
            return this;
        }

        FieldVolume drift(Drift kind) {
            this.drift = kind;
            this.driftCount = -1;
            return this;
        }

        /** {@code count} drifting shapes of {@code kind} in place of the number the radius gives. */
        FieldVolume drift(Drift kind, int count) {
            this.drift = kind;
            this.driftCount = Math.max(0, count);
            return this;
        }

        /** A further strength on every surface, for a field that thins as it ages. */
        FieldVolume fade(double share) {
            this.strength = Math.max(0.0D, Math.min(1.0D, share));
            return this;
        }

        /** Draws this tick as seen from this client's camera. */
        Drawn draw() {
            return draw(viewer(k));
        }

        /** Draws this tick as seen from {@code viewer}, the camera or null without one. */
        Drawn draw(Vec3 viewer) {
            Vec3 center = k.anchor();
            Vec3 floor = floor();
            boolean inside = inside(viewer);
            double fade = envelope() * strength;
            Drawn drawn = new Drawn(fade, inside, floor, center);
            if (fade <= 0.0D) {
                return drawn;
            }
            int slot = FIRST_SLOT;
            if (floor != null) {
                double reach = floorRadius(floor) * floorReach;
                if (reach > 0.05D) {
                    k.mesh(slot, WorldMeshes.disc(floorTexture, floor, 0.0D, reach).segments(32).repeat(Shells.tiles(reach))
                            .fades(1.0D, 0.0D).tint(floorTint == null ? tint : floorTint).alpha(floorAlpha * fade));
                }
            }
            slot++;
            WorldMeshes.Mesh skin = skin(center);
            if (inside) {
                skin = far(skin, center, viewer);
            }
            k.mesh(slot++, skin.tint(tint).alpha(shellAlpha * fade));
            if (!inside) {
                drift(slot, center, fade);
            }
            return drawn;
        }

        /** What a look built on the volume needs this tick: its strength, whether the viewer is inside, its floor and centre. */
        record Drawn(double strength, boolean inside, Vec3 floor, Vec3 center) {
        }

        /**
         * Where the floor disc lies: the ground under the field, or for a dome or cylinder over open air its own foot. A
         * sphere looks near its middle, then near its bottom, and shows no floor when no ground is in reach.
         */
        private Vec3 floor() {
            Vec3 ground = k.groundAt(k.anchor());
            if (shape != Hull.SPHERE) {
                return ground == null ? k.anchor().add(0.0D, CueKit.GROUND_LIFT, 0.0D) : ground;
            }
            return ground != null ? ground : k.groundAt(k.anchor().add(0.0D, -radius, 0.0D));
        }

        private double envelope() {
            double rise = Shells.ease((k.age() + 1.0D) / FADE_IN);
            int end = k.attached() ? k.integer("ticks", 0) : k.lifetime() > 1 ? k.lifetime() : 0;
            if (end <= 0) {
                return rise;
            }
            return Math.min(rise, Shells.ease((double) (end - k.age()) / FADE_OUT));
        }

        /**
         * Whether {@code viewer} (the local eye, or null) is inside the shell or within {@link #CLEARANCE} of it; always
         * true when the field follows this client's own player.
         */
        boolean inside(Vec3 viewer) {
            if (k.followsSelf()) {
                return true;
            }
            if (viewer == null) {
                return false;
            }
            double reach = radius + CLEARANCE;
            Vec3 offset = viewer.subtract(k.anchor());
            if (shape == Hull.SPHERE) {
                return offset.lengthSquared() < reach * reach;
            }
            if (offset.y() < -CLEARANCE) {
                return false;
            }
            if (shape == Hull.DOME) {
                return offset.lengthSquared() < reach * reach;
            }
            return offset.x() * offset.x() + offset.z() * offset.z() < reach * reach && offset.y() < height + CLEARANCE;
        }

        /** Radius of the floor disc: the field's footprint, or where a sphere meets the ground. */
        private double floorRadius(Vec3 floor) {
            if (shape != Hull.SPHERE) {
                return radius;
            }
            double below = Math.abs(k.anchor().y() - floor.y());
            return below >= radius ? 0.0D : Math.sqrt(radius * radius - below * below);
        }

        private WorldMeshes.Mesh skin(Vec3 center) {
            return switch (shape) {
                case SPHERE -> Shells.sphere(shellTexture, center, radius);
                case DOME -> Shells.dome(shellTexture, center, radius);
                case CYLINDER -> cylinder(center);
            };
        }

        /** A squat lathe standing on the ground whose crown rounds in and thins, like a held cloud's top. */
        private WorldMeshes.Mesh cylinder(Vec3 base) {
            double[] radii = new double[CYLINDER_REACH.length];
            double[] heights = new double[CYLINDER_RISE.length];
            for (int index = 0; index < radii.length; index++) {
                radii[index] = CYLINDER_REACH[index] * radius;
                heights[index] = CYLINDER_RISE[index] * height;
            }
            int tiles = Shells.tiles(radius);
            return WorldMeshes.lathe(shellTexture, base, radii, heights).segments(Math.max(24, Math.min(64, tiles * 6))).repeat(tiles)
                    .fades(CYLINDER_FADES);
        }

        /** The half of {@code skin} beyond the field's middle as seen from {@code viewer}, soft at its cut edges. */
        private WorldMeshes.Mesh far(WorldMeshes.Mesh skin, Vec3 center, Vec3 viewer) {
            Vec3 away = viewer == null ? Vec3.ZERO : CueKit.flat(center.subtract(viewer));
            if (away.lengthSquared() < 0.09D) {
                away = CueKit.flat(k.look());
            }
            double facing = Math.atan2(-away.z(), away.x());
            return skin.sweep(facing - Math.PI * 0.5D, facing + Math.PI * 0.5D).repeat(Math.max(1, Shells.tiles(radius) / 2))
                    .ends(0.2D, 0.2D);
        }

        private void drift(int slot, Vec3 center, double fade) {
            if (drift == Drift.NONE) {
                return;
            }
            Vec3 base = shape == Hull.SPHERE ? center.add(0.0D, -radius * 0.5D, 0.0D) : center;
            double tall = shape == Hull.CYLINDER ? height : radius;
            int count = driftCount >= 0 ? driftCount : switch (drift) {
                case SMOKE -> Math.max(3, Math.min(5, (int) Math.round(radius * 1.2D)));
                case CLOUD -> Math.max(3, Math.min(6, (int) Math.round(radius * 1.5D)));
                case DUST -> Math.max(6, Math.min(10, (int) Math.round(radius * 2.5D)));
                case NONE -> 0;
            };
            for (int index = 0; index < count; index++) {
                double angle = index * GOLDEN + k.age() * 0.008D * (1.0D + (index % 3) * 0.3D);
                double reach = radius * (0.25D + 0.5D * fraction(index * 0.618D));
                double rise = tall * (0.2D + 0.45D * fraction(index * 0.377D + 0.2D)) + Math.sin(k.age() * 0.03D + index) * 0.08D;
                Vec3 at = base.add(Math.cos(angle) * reach, rise, Math.sin(angle) * reach);
                switch (drift) {
                    case SMOKE -> k.mesh(slot + index, tongue(at, index).tint(tint).alpha(shellAlpha * 1.1D * fade));
                    case CLOUD -> k.mesh(slot + index, Shells.sphere(SOFT, at, lump(index), radius * 0.3D).tint(tint)
                            .alpha(shellAlpha * fade));
                    case DUST -> k.mesh(slot + index, mote(at, index).tint(tint).alpha(Math.min(1.0D, shellAlpha * 2.0D) * fade));
                    case NONE -> {
                    }
                }
            }
        }

        /** A smoke tongue: a soft strip that rises and leans as it slowly turns. */
        private WorldMeshes.Mesh tongue(Vec3 at, int index) {
            double size = Math.min(1.2D, radius * 0.3D);
            double sway = k.age() * 0.02D + index * 1.7D;
            Vec3[] points = new Vec3[4];
            for (int step = 0; step < points.length; step++) {
                double share = step / 3.0D;
                points[step] = new Vec3(Math.cos(sway + share * 1.4D) * size * share, share * size * 1.2D,
                        Math.sin(sway + share * 1.4D) * size * share);
            }
            return WorldMeshes.ribbon(SOFT, at, points, new double[]{size * 0.2D, size * 0.55D, size * 0.5D, size * 0.15D});
        }

        private double lump(int index) {
            return radius * (0.2D + 0.08D * fraction(index * 0.43D)) * (1.0D + 0.06D * Math.sin(k.age() * 0.04D + index));
        }

        /** A grain of stone dust: a small block that hangs and turns slowly. */
        private WorldMeshes.Mesh mote(Vec3 at, int index) {
            double edge = 0.05D + 0.03D * fraction(index * 0.29D);
            float turn = (float) (k.age() * 0.03D + index);
            return WorldMeshes.box(at, new Transform(Vec3.ZERO, Quat.axisAngle(0.3F, 1.0F, 0.2F, turn), new Vec3(edge, edge, edge),
                    Quat.IDENTITY));
        }

        private static double fraction(double value) {
            return value - Math.floor(value);
        }

        private static Drift drift(String name) {
            for (Drift kind : Drift.values()) {
                if (kind.name().equalsIgnoreCase(name)) {
                    return kind;
                }
            }
            return Drift.NONE;
        }
    }

    /** The three shells a field can hold: a ball, a dome on the ground, or an upright cylinder (boxes draw as one). */
    private enum Hull {
        SPHERE, DOME, CYLINDER;

        static Hull of(String name) {
            return switch (name) {
                case "SPHERE" -> SPHERE;
                case "CYLINDER", "BOX" -> CYLINDER;
                default -> DOME;
            };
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
