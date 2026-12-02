package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/**
 * Elemental surface looks: seeded lightning, rings of flame, water crowns and surf, spikes of bone, ice or iron, slash
 * crescents and scorched ground. Each also stands alone as an {@code adapt:look/*} cue whose length is its {@code ticks}.
 */
public final class ElementLooks {
    public static final Id BOLT = Id.adapt("look/bolt");
    public static final Id FLAMES = Id.adapt("look/flames");
    public static final Id SPLASH = Id.adapt("look/splash");
    public static final Id SPIKES = Id.adapt("look/spikes");
    public static final Id SLASH = Id.adapt("look/slash");
    public static final Id SCORCH = Id.adapt("look/scorch");
    static final Id BOLT_TEXTURE = Shells.texture("bolt");
    static final Id FLAME_TEXTURE = Shells.texture("flame");
    static final Id SOUL_FLAME_TEXTURE = Shells.texture("soul_flame");
    static final Id SPLASH_TEXTURE = Shells.texture("splash");
    static final Id FOAM_TEXTURE = Shells.texture("foam");
    static final Id BONE_TEXTURE = Shells.texture("bone_spikes");
    static final Id ICE_TEXTURE = Shells.texture("ice_spikes");
    static final Id TEETH_TEXTURE = Shells.texture("teeth");
    static final Id SLASH_TEXTURE = Shells.texture("slash");
    static final Id EMBER_TEXTURE = Shells.texture("ember");
    static final int STORM = 0x8FB4FF;
    static final int WHITE = 0xFFFFFF;
    /** Share of the slash texture's width the crescent covers. */
    private static final double CRESCENT = 21.0D / 64.0D;
    /** Mesh slots one bolt may use, so a caller can place several bolts in one cue. */
    public static final int BOLT_SLOTS = 40;

    private ElementLooks() {
    }

    static void register() {
        look(BOLT, ElementLooks::boltCue);
        look(FLAMES, ElementLooks::flamesCue);
        look(SPLASH, ElementLooks::splashCue);
        look(SPIKES, ElementLooks::spikesCue);
        look(SLASH, ElementLooks::slashCue);
        look(SCORCH, ElementLooks::scorchCue);
    }

    private static void look(Id id, CueSet.Drawing drawing) {
        CueRuntime.register(id, (CueInstance cue) -> {
            int ticks = Math.max(2, Math.min(200, cue.args().integer("ticks", 12)));
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                drawing.draw(kit);
            }
            return cue.age() + 1 < ticks;
        });
    }

    /** Full for {@code hold} ticks, then fading out evenly over the rest of the cue's life. */
    static double strike(CueKit k, int hold) {
        if (k.age() < hold) {
            return 1.0D;
        }
        return Shells.ease((k.lifetime() - k.age()) / (double) Math.max(1, k.lifetime() - hold));
    }

    /**
     * A lightning bolt from {@code from} to {@code to}: a white core inside a tinted glow, jagged by this cue's seed so
     * it keeps one shape for its whole life, with a fork when it is long enough. Uses {@link #BOLT_SLOTS} slots.
     */
    static void bolt(CueKit k, int slot, Vec3 from, Vec3 to, double width, double strength, int tint) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.1D || strength <= 0.0D) {
            return;
        }
        Random shape = new Random(k.seed() ^ (slot * 0x632BE59BD9B4E019L));
        Vec3 side = CueKit.side(span).normalize();
        Vec3 lift = side.cross(span.multiply(1.0D / length)).normalize();
        int steps = Math.max(3, Math.min(12, (int) Math.round(length / 0.7D)));
        double jag = Math.min(0.7D, 0.16D + length * 0.06D);
        Vec3[] points = new Vec3[steps + 1];
        points[0] = from;
        points[steps] = to;
        for (int index = 1; index < steps; index++) {
            double pin = Math.sin(Math.PI * index / steps);
            Vec3 offset = side.multiply(shape.nextGaussian() * jag * pin).add(lift.multiply(shape.nextGaussian() * jag * 0.6D * pin));
            points[index] = from.add(span.multiply((double) index / steps)).add(offset);
        }
        int used = 0;
        for (int index = 0; index < steps && used + 2 <= 30; index++) {
            segment(k, slot + used, points[index], points[index + 1], width, strength, tint);
            used += 2;
        }
        if (steps >= 5) {
            int at = 1 + shape.nextInt(steps - 3);
            Vec3 start = points[at];
            Vec3 ahead = points[Math.min(steps, at + 2)].subtract(start);
            Vec3 out = side.multiply(shape.nextBoolean() ? 1.0D : -1.0D).multiply(ahead.length() * 0.6D);
            Vec3 last = start;
            for (int index = 1; index <= 3 && used + 2 <= BOLT_SLOTS; index++) {
                double t = index / 3.0D;
                Vec3 next = start.add(ahead.multiply(t * 0.8D)).add(out.multiply(t)).add(lift.multiply(shape.nextGaussian() * jag * 0.5D));
                segment(k, slot + used, last, next, width * (0.7D - 0.15D * index), strength * 0.85D, tint);
                used += 2;
                last = next;
            }
        }
    }

    private static void segment(CueKit k, int slot, Vec3 from, Vec3 to, double width, double strength, int tint) {
        Vec3 along = to.subtract(from);
        double length = along.length();
        if (length < 1.0E-3D) {
            return;
        }
        double core = Math.max(0.012D, width * 0.8D);
        k.mesh(slot, WorldMeshes.lathe(BOLT_TEXTURE, from, new double[]{core, core}, new double[]{length + core, -core * 0.5D})
                .axis(along).segments(5).rows(0.0D, Math.max(1.0D, length / 0.5D)).tint(WHITE).alpha(strength));
        double glow = core * 2.8D;
        k.mesh(slot + 1, WorldMeshes.lathe(BOLT_TEXTURE, from, new double[]{glow, glow}, new double[]{length + glow * 0.3D, 0.0D})
                .axis(along).segments(6).rows(0.0D, Math.max(1.0D, length / 0.5D)).tint(tint).alpha(strength * 0.45D));
    }

    /**
     * A ring of flame tongues standing round {@code center}, {@code height} tall; two layers drift against each other.
     * {@code soul} burns blue.
     */
    static void flames(CueKit k, int slot, Vec3 center, double radius, double height, double strength, boolean soul) {
        if (strength <= 0.0D || height <= 0.01D) {
            return;
        }
        Id texture = soul ? SOUL_FLAME_TEXTURE : FLAME_TEXTURE;
        double r = Math.max(0.15D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / 0.9D));
        int segments = Math.max(12, Math.min(96, tiles * 6));
        k.mesh(slot, WorldMeshes.band(texture, center, r, 0.0D, height).segments(segments).repeat(tiles)
                .scroll(k.age() * 0.012D, 0.0D).tint(WHITE).alpha(strength));
        k.mesh(slot + 1, WorldMeshes.band(texture, center, r * 0.86D, 0.0D, height * 0.7D).segments(segments).repeat(tiles + 1)
                .scroll(0.5D - k.age() * 0.017D, 0.0D).tint(WHITE).alpha(strength * 0.85D));
    }

    /** A crown of water thrown up round {@code center}, flaring outward to {@code height}, with surf at its foot. */
    static void splash(CueKit k, int slot, Vec3 center, double radius, double height, double strength) {
        if (strength <= 0.0D) {
            return;
        }
        double r = Math.max(0.2D, radius);
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * r / 1.1D));
        int segments = Math.max(16, Math.min(96, tiles * 6));
        if (height > 0.02D) {
            k.mesh(slot, WorldMeshes.lathe(SPLASH_TEXTURE, center, new double[]{r * 1.3D, r * 1.08D, r}, new double[]{height, height * 0.45D, 0.0D})
                    .segments(segments).repeat(tiles).fades(1.0D, 1.0D, 0.6D).tint(0xD6EEFF).alpha(strength));
        }
        ripple(k, slot + 1, center, r + 0.3D, 0.4D, strength * 0.9D);
    }

    /** A band of surf lying on the water or ground whose outer edge sits at {@code radius}. */
    static void ripple(CueKit k, int slot, Vec3 center, double radius, double width, double strength) {
        double outer = Math.max(0.15D, radius);
        double inner = Math.max(0.02D, outer - Math.max(0.1D, width));
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * outer / 2.0D));
        k.mesh(slot, WorldMeshes.disc(FOAM_TEXTURE, center.add(0.0D, 0.06D, 0.0D), inner, outer)
                .segments(Math.max(24, Math.min(96, tiles * 8))).repeat(tiles).tint(0xE4F4FF).alpha(strength));
    }

    /** As {@link #ripple}, square to {@code axis} instead of lying flat, tinted {@code tint}. */
    static void ring(CueKit k, int slot, Vec3 center, Vec3 axis, double radius, double width, double strength, int tint) {
        double outer = Math.max(0.1D, radius);
        double inner = Math.max(0.02D, outer - Math.max(0.06D, width));
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * outer / 2.0D));
        k.mesh(slot, WorldMeshes.disc(FOAM_TEXTURE, center, inner, outer).axis(axis).segments(Math.max(24, Math.min(96, tiles * 8)))
                .repeat(tiles).tint(tint).alpha(strength));
    }

    /** {@link #ring} running out from {@code from} to {@code to} over the cue's life and fading as it goes. */
    static void ring(CueKit k, int slot, Vec3 center, Vec3 axis, double from, double to, int tint) {
        double run = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double strength = Looks.strength(k, 1.0D, Math.max(2.0D, k.lifetime() * 0.6D));
        ring(k, slot, center, axis, from + (to - from) * run, Math.min(0.5D, 0.15D + Math.abs(to - from) * 0.2D), strength, tint);
    }

    /** A whirling funnel of water from {@code base} along {@code axis}, {@code radius} wide at its mouth. */
    static void whirl(CueKit k, int slot, Vec3 base, Vec3 axis, double radius, double length, double spin, double strength, int tint) {
        double r = Math.max(0.1D, radius);
        k.mesh(slot, WorldMeshes.lathe(Shells.texture("swirl"), base, new double[]{r, r * 0.55D, r * 0.2D}, new double[]{length, length * 0.5D, 0.0D})
                .axis(axis).segments(28).repeat(3.0D).rows(0.0D, Math.max(1.0D, length / 1.2D)).scroll(spin, -spin * 0.6D)
                .fades(1.0D, 0.8D, 0.2D).tint(tint).alpha(strength));
    }

    /** The spikes texture for {@code kind}: 0 bone, 1 ice, 2 iron teeth. */
    static Id spikeTexture(int kind) {
        return kind == 1 ? ICE_TEXTURE : kind == 2 ? TEETH_TEXTURE : BONE_TEXTURE;
    }

    /**
     * A ring of spikes standing out of the ground round {@code center} to {@code height}, leaning in by {@code lean}
     * (a share of the radius; negative leans out). {@code pitch} is the width of one spike group in blocks.
     */
    static void spikes(CueKit k, int slot, Vec3 center, Id texture, double radius, double height, double lean, double pitch,
                       double strength, int tint) {
        spikes(k, slot, center, Vec3.UP, texture, radius, height, lean, pitch, strength, tint);
    }

    /** As {@link #spikes(CueKit, int, Vec3, Id, double, double, double, double, double, int)}, pointing along {@code axis}. */
    static void spikes(CueKit k, int slot, Vec3 center, Vec3 axis, Id texture, double radius, double height, double lean,
                       double pitch, double strength, int tint) {
        if (strength <= 0.0D || height <= 0.01D) {
            return;
        }
        double r = Math.max(0.1D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / Math.max(0.2D, pitch)));
        double top = Math.max(0.03D, r * (1.0D - lean));
        k.mesh(slot, WorldMeshes.lathe(texture, center, new double[]{top, r}, new double[]{height, 0.0D}).axis(axis)
                .segments(Math.max(12, Math.min(128, tiles * 4))).repeat(tiles).tint(tint).alpha(strength));
    }


    /**
     * A crescent of light {@code radius} out from {@code center} in the plane square to {@code normal}, its middle toward
     * {@code facing} turned on by {@code sweep} radians, {@code width} deep.
     */
    static void slash(CueKit k, int slot, Vec3 center, Vec3 normal, Vec3 facing, double radius, double width, double sweep,
                      double strength, int tint) {
        if (strength <= 0.0D) {
            return;
        }
        Vec3 up = normal.normalize();
        Vec3 side = Math.abs(up.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(up.z(), 0.0D, -up.x()).normalize();
        Vec3 front = up.cross(side);
        double middle = Math.atan2(facing.dot(front), facing.dot(side));
        double turn = middle + sweep - Math.PI * CRESCENT;
        double outer = Math.max(0.2D, radius);
        k.mesh(slot, WorldMeshes.disc(SLASH_TEXTURE, center, Math.max(0.02D, outer - width), outer).axis(up).segments(64)
                .repeat(1.0D).turn(turn).tint(tint).alpha(strength));
    }

    /** Scorched ground in a ring whose glowing outer edge sits at {@code radius}. */
    static void scorch(CueKit k, int slot, Vec3 center, double radius, double width, double strength) {
        double outer = Math.max(0.15D, radius);
        double inner = Math.max(0.02D, outer - Math.max(0.1D, width));
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * outer / 2.0D));
        k.mesh(slot, WorldMeshes.disc(EMBER_TEXTURE, center.add(0.0D, 0.05D, 0.0D), inner, outer)
                .segments(Math.max(24, Math.min(96, tiles * 8))).repeat(tiles).tint(WHITE).alpha(strength));
    }

    /** Rises over {@code in} ticks, holds, and sinks over the last {@code out}: the height share for a standing look. */
    static double stand(CueKit k, double in, double out) {
        return Math.min(Shells.ease((k.age() + 1.0D) / in), Shells.ease((k.lifetime() - k.age()) / out));
    }

    private static void boltCue(CueKit k) {
        Vec3 target = k.entity("target");
        Vec3 to = target == null ? k.vector("to", k.at(0.0D, 3.0D, 0.0D)) : target.add(0.0D, 1.0D, 0.0D);
        int tint = k.color("color", null) == null ? STORM : k.color("color", null).packed();
        bolt(k, 0, k.anchor(), to, k.number("width", 0.05D), strike(k, 2), tint);
    }

    private static void flamesCue(CueKit k) {
        double rise = stand(k, 4.0D, Math.max(4.0D, k.lifetime() * 0.4D));
        flames(k, 0, k.anchor(), k.number("radius", 1.0D), k.number("height", 0.8D) * rise, Math.min(1.0D, rise * 1.5D),
                k.flag("soul"));
    }

    private static void splashCue(CueKit k) {
        double life = (k.age() + 1.0D) / k.lifetime();
        double radius = k.number("radius", 0.8D);
        double up = Math.sin(Math.PI * Math.min(1.0D, life * 1.4D));
        double fade = Shells.ease((k.lifetime() - k.age()) / Math.max(3.0D, k.lifetime() * 0.5D));
        splash(k, 0, k.anchor(), radius * (0.7D + 0.5D * life), k.number("height", 1.0D) * up, fade);
    }

    private static void spikesCue(CueKit k) {
        int kind = k.integer("kind", 0);
        double rise = stand(k, 3.0D, Math.max(3.0D, k.lifetime() * 0.35D));
        double radius = k.number("radius", 1.0D);
        double lean = k.number("lean", 0.15D);
        if (k.flag("close")) {
            double snap = Shells.ease((k.age() + 1.0D) / Math.max(2.0D, k.lifetime() * 0.3D));
            lean = -0.25D + 0.85D * snap;
        }
        int tint = k.color("color", null) == null ? WHITE : k.color("color", null).packed();
        spikes(k, 0, k.anchor(), spikeTexture(kind), radius, k.number("height", 0.8D) * rise, lean,
                kind == 2 ? 0.5D : 0.9D, Math.min(1.0D, rise * 2.0D), tint);
    }

    private static void slashCue(CueKit k) {
        Vec3 facing = k.vector("facing", k.look());
        Vec3 normal = k.vector("normal", Vec3.UP);
        double sweep = Math.toRadians(k.number("sweep", 70.0D));
        double swing = Shells.ease((k.age() + 1.0D) / Math.max(2.0D, k.lifetime() * 0.6D));
        int tint = k.color("color", null) == null ? Looks.tint(k) : k.color("color", null).packed();
        slash(k, 0, k.anchor(), normal, facing, k.number("radius", 1.6D), k.number("width", 0.6D), (swing - 0.5D) * sweep,
                Looks.strength(k, 1.0D, Math.max(2.0D, k.lifetime() * 0.5D)), tint);
    }

    private static void scorchCue(CueKit k) {
        double from = k.number("from", 0.3D);
        double to = k.number("radius", 2.0D);
        double run = Shells.ease((k.age() + 1.0D) / Math.max(2.0D, k.lifetime() * 0.5D));
        scorch(k, 0, k.anchor(), from + (to - from) * run, Math.min(1.2D, 0.4D + to * 0.15D),
                Looks.strength(k, 2.0D, Math.max(3.0D, k.lifetime() * 0.5D)));
    }
}
