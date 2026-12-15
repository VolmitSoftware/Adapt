package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Growing and living looks for herbalism and taming: sprouting grass, creeping ground cover, opening petals, roots,
 * swept crescents, paw prints, a collar, a leash and a bee swarm; plus the aura beam that circles an aura's edge. The
 * sprouts and collar also stand alone as {@code adapt:look/*} cues that run for their {@code ticks} argument.
 */
public final class NatureLooks {
    public static final Id SPROUTS = Id.adapt("look/sprouts");
    public static final Id COLLAR = Id.adapt("look/collar");
    public static final Id AURA_BEAM = Id.adapt("look/aura_beam");
    private static final Id SPROUTS_TEXTURE = Shells.texture("sprouts");
    private static final Id CREEP_TEXTURE = Shells.texture("creep");
    private static final Id PETAL_TEXTURE = Shells.texture("petal");
    private static final Id LEAVES_TEXTURE = Shells.texture("leaves");
    private static final Id CRESCENT_TEXTURE = Shells.texture("crescent");
    private static final Id ROOTS_TEXTURE = Shells.texture("roots");
    private static final Id BEES_TEXTURE = Shells.texture("bees");
    private static final Id PAWS_TEXTURE = Shells.texture("paws");
    private static final Id COLLAR_TEXTURE = Shells.texture("collar");
    private static final Id LEASH_TEXTURE = Shells.texture("leash");
    private static final Id BEAM_TEXTURE = Shells.texture("beam");
    private static final int BEAM_FADE = 10;
    private static final int POLLEN = 0xF4D860;
    private static final Map<CueInstance, Integer> BEAM_OUT = new WeakHashMap<>();
    private static final double BEAM_SPEED = 0.2D;
    private static final double BEAM_PIXEL = 0.06D;
    private static final Map<Double, double[]> BEAM_ORBIT = new HashMap<>();

    private NatureLooks() {
    }

    static void register() {
        look(SPROUTS, NatureLooks::sproutsCue);
        look(COLLAR, NatureLooks::collarCue);
        CueRuntime.register(AURA_BEAM, NatureLooks::auraBeam);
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

    /** A ring of grass blades {@code height} tall standing at {@code radius}. */
    static void sprouts(CueKit k, int slot, Vec3 center, double radius, double height, double strength, int tint) {
        double r = Math.max(0.15D, radius);
        int tiles = Math.max(3, (int) Math.round(Math.PI * r));
        k.mesh(slot, WorldMeshes.band(SPROUTS_TEXTURE, center, r, 0.0D, Math.max(0.02D, height))
                .segments(Math.max(16, Math.min(96, tiles * 4))).panels(SurfaceProfile.LEAVES).repeat(tiles).tint(tint).alpha(strength));
    }

    /** Ground cover spread out to {@code radius}: a ragged creeping front over a fainter, filled middle. */
    static void creep(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        double r = Math.max(0.15D, radius);
        int tiles = Math.max(3, (int) Math.round(Math.PI * r));
        int segments = Math.max(16, Math.min(96, tiles * 6));
        double inner = Math.max(0.02D, r - 0.5D);
        k.mesh(slot, WorldMeshes.disc(CREEP_TEXTURE, center.add(0.0D, 0.035D, 0.0D), inner, r).segments(segments)
                .repeat(tiles).tint(tint).alpha(strength));
        if (inner > 0.1D) {
            k.mesh(slot + 1, WorldMeshes.disc(CREEP_TEXTURE, center.add(0.0D, 0.025D, 0.0D), 0.01D, inner + 0.05D)
                    .segments(segments).repeat(tiles).rows(0.0D, 0.3D).tint(tint).alpha(strength * 0.45D));
        }
    }

    /** {@code petals} petals {@code radius} long round {@code center}, closed as a bud at 0 and laid open at 1. */
    static void bloom(CueKit k, int slot, Vec3 center, double radius, int petals, double open, double strength, int tint) {
        double o = Math.max(0.0D, Math.min(1.0D, open));
        double tipR = radius * (0.22D + 0.78D * o);
        double tipH = radius * (0.95D - 0.8D * o);
        k.mesh(slot, WorldMeshes.lathe(PETAL_TEXTURE, center, new double[]{tipR, tipR * 0.6D, 0.03D},
                        new double[]{tipH, tipH * 0.45D + radius * 0.05D, 0.0D})
                .segments(Math.max(20, petals * 8)).repeat(Math.max(3, petals)).rows(1.0D, 0.0D).tint(tint).alpha(strength));
        k.mesh(slot + 1, WorldMeshes.disc(LEAVES_TEXTURE, center.add(0.0D, tipH * 0.2D + 0.02D, 0.0D), 0.0D, radius * 0.2D)
                .segments(12).repeat(1.0D).rows(0.0D, 0.25D).tint(POLLEN).alpha(strength));
    }

    /** Roots fanning out over the ground to {@code radius}. */
    static void roots(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        k.mesh(slot, WorldMeshes.disc(ROOTS_TEXTURE, center.add(0.0D, 0.04D, 0.0D), 0.02D, Math.max(0.2D, radius))
                .segments(32).repeat(2.0D).tint(tint).alpha(strength));
    }

    /**
     * A swept edge lying on the ground at {@code radius}, its bright head toward world angle {@code angle} (radians from
     * +x toward +z). Its tail trails toward larger angles, so a sweep runs the angle down.
     */
    static void crescent(CueKit k, int slot, Vec3 center, double radius, double width, double angle, double strength, int tint) {
        double r = Math.max(0.2D, radius);
        k.mesh(slot, WorldMeshes.disc(CRESCENT_TEXTURE, center, Math.max(0.02D, r - width), r).segments(64).repeat(1.0D)
                .turn(headTurn(angle)).tint(tint).alpha(strength));
    }

    /** As {@link #crescent} standing upright from {@code low} to {@code high}, a guard or a slash wrapped round the anchor. */
    static void crescentWall(CueKit k, int slot, Vec3 center, double radius, double low, double high, double angle,
                             double strength, int tint) {
        k.mesh(slot, WorldMeshes.band(CRESCENT_TEXTURE, center, Math.max(0.2D, radius), low, high).segments(48).repeat(1.0D)
                .turn(headTurn(angle)).tint(tint).alpha(strength));
    }

    /** World angle of a horizontal direction, radians from +x toward +z. */
    static double angle(Vec3 direction) {
        return Math.atan2(direction.z(), direction.x());
    }

    /** The mesh turn that puts the crescent texture's head (a quarter of the way round it) at world angle {@code angle}. */
    private static double headTurn(double angle) {
        return -angle - Math.PI * 0.5D;
    }

    /** A ring of paw prints whose outer edge lies at {@code radius}. */
    static void paws(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        double r = Math.max(0.5D, radius);
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * r));
        k.mesh(slot, WorldMeshes.disc(PAWS_TEXTURE, center.add(0.0D, 0.04D, 0.0D), r - 0.5D, r)
                .segments(Math.max(24, Math.min(96, tiles * 6))).repeat(tiles).tint(tint).alpha(strength));
    }

    /** A studded collar strap round {@code center}. */
    static void collar(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        double r = Math.max(0.12D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / 0.5D));
        k.mesh(slot, WorldMeshes.band(COLLAR_TEXTURE, center, r, -0.07D, 0.07D).segments(Math.max(16, tiles * 8)).repeat(tiles)
                .tint(tint).alpha(strength));
    }

    /** A rope lead from {@code from} to {@code to}, slack enough to dip in the middle. */
    static void leash(CueKit k, int slot, Vec3 from, Vec3 to, double strength) {
        leash(k, slot, from, to, strength, 0xFFFFFF);
    }

    /** As {@link #leash(CueKit, int, Vec3, Vec3, double)} dyed by {@code tint}. */
    static void leash(CueKit k, int slot, Vec3 from, Vec3 to, double strength, int tint) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.05D) {
            return;
        }
        double sag = Math.min(0.6D, length * 0.08D);
        Vec3 previous = from;
        for (int part = 1; part <= 4; part++) {
            double t = part / 4.0D;
            Vec3 next = from.add(span.multiply(t)).add(0.0D, -sag * 4.0D * t * (1.0D - t), 0.0D);
            Vec3 piece = next.subtract(previous);
            double reach = piece.length();
            if (reach > 0.01D) {
                k.mesh(slot + part - 1, WorldMeshes.lathe(LEASH_TEXTURE, previous, new double[]{0.035D, 0.035D},
                        new double[]{reach, 0.0D}).axis(piece).segments(6).rows(0.0D, reach / 0.25D).tint(tint).alpha(strength));
            }
            previous = next;
        }
    }

    /** A few bees circling {@code center} at {@code radius}. */
    static void swarm(CueKit k, int slot, Vec3 center, double radius, double spin, double strength) {
        k.mesh(slot, WorldMeshes.band(BEES_TEXTURE, center, Math.max(0.2D, radius), -0.12D, 0.12D).segments(24).repeat(3.0D)
                .scroll(spin, 0.0D).alpha(strength));
    }

    /** A band of leaves {@code height} tall round {@code center}: a wreath, a vine wrap or a fall of wilted leaves. */
    static void wreath(CueKit k, int slot, Vec3 center, double radius, double height, double strength, int tint) {
        double r = Math.max(0.15D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * r));
        k.mesh(slot, WorldMeshes.band(LEAVES_TEXTURE, center, r, -height * 0.5D, height * 0.5D).segments(Math.max(16, tiles * 8))
                .repeat(tiles).rows(0.0D, Math.max(0.1D, height)).tint(tint).alpha(strength));
    }

    /** A ball of leaves round {@code center}. */
    static void leafBall(CueKit k, int slot, Vec3 center, double radius, double strength, int tint) {
        int tiles = Math.max(2, (int) Math.round(Math.PI * radius));
        k.mesh(slot, WorldMeshes.sphere(LEAVES_TEXTURE, center, Math.max(0.1D, radius), 10, 0.0D, 1.0D).segments(24)
                .repeat(tiles).rows(0.0D, tiles * 0.5D).tint(tint).alpha(strength));
    }

    private static void sproutsCue(CueKit k) {
        double from = k.number("from", 0.3D);
        double to = k.number("radius", 1.5D);
        double grow = Shells.ease((k.age() + 1.0D) / Math.max(2.0D, k.lifetime() * 0.35D));
        double strength = Looks.strength(k, 2.0D, Math.max(3.0D, k.lifetime() * 0.4D));
        sprouts(k, 0, k.anchor().add(0.0D, 0.02D, 0.0D), from + (to - from) * grow, k.number("height", 0.35D) * (0.3D + 0.7D * grow),
                strength, Looks.tint(k));
    }

    private static void collarCue(CueKit k) {
        Vec3 on = k.entity("on");
        Vec3 at = (on == null ? k.anchor() : on).add(0.0D, k.number("lift", 0.6D), 0.0D);
        double radius = k.number("radius", 0.35D);
        double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
        collar(k, 0, at, radius * (1.5D - 0.5D * cinch), Looks.strength(k, 2.0D, Math.max(3.0D, k.lifetime() * 0.4D)),
                Looks.tint(k));
    }

    /**
     * A thin shaft of light from the feet to above the head of the player it follows, circling them slowly at the
     * aura's {@code radius}. Only that player sees it; {@code out} fades it away before the server ends it.
     */
    /**
     * The orbit angle for the beam keyed by {@code phase}: it advances by a fixed speed along the circle each tick, so
     * a changed radius or a restarted cue carries on from where the pixel was instead of jumping.
     */
    static double orbit(double phase, int age, double radius) {
        double[] state = BEAM_ORBIT.get(phase);
        if (state == null || age < state[1] - 1.0D) {
            state = state == null ? new double[]{phase, age} : new double[]{state[0], age};
            BEAM_ORBIT.put(phase, state);
            return state[0];
        }
        if (age > state[1]) {
            state[0] += (age - state[1]) * BEAM_SPEED / Math.max(1.0D, radius);
            state[1] = age;
        }
        return state[0];
    }

    private static boolean auraBeam(CueInstance cue) {
        CueKit k = CueKit.of(cue, Integer.MAX_VALUE);
        if (k == null || !k.followsSelf()) {
            return true;
        }
        double strength = Shells.ease((k.age() + 1.0D) / 20.0D);
        if (k.flag("out")) {
            int start = BEAM_OUT.computeIfAbsent(cue, (CueInstance ignored) -> k.age());
            strength *= Shells.ease((BEAM_FADE - (k.age() - start)) / (double) BEAM_FADE);
        } else {
            BEAM_OUT.remove(cue);
        }
        if (strength <= 0.01D) {
            return true;
        }
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        double angle = orbit(k.number("phase", 0.0D), k.age(), radius);
        double height = k.number("height", 2.0D) * 0.6D;
        Vec3 center = k.anchor().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
        int tint = Looks.tint(k);
        double[] cube = {BEAM_PIXEL, BEAM_PIXEL};
        double[] glow = {BEAM_PIXEL * 2.5D, BEAM_PIXEL * 2.5D};
        k.mesh(0, WorldMeshes.lathe(BEAM_TEXTURE, center.add(0.0D, -BEAM_PIXEL, 0.0D), cube,
                new double[]{BEAM_PIXEL * 2.0D, 0.0D}).segments(4).tint(tint).alpha(0.9D * strength));
        k.mesh(1, WorldMeshes.lathe(BEAM_TEXTURE, center.add(0.0D, -BEAM_PIXEL * 2.5D, 0.0D), glow,
                new double[]{BEAM_PIXEL * 5.0D, 0.0D}).segments(4).tint(tint).alpha(0.18D * strength));
        return true;
    }
}
