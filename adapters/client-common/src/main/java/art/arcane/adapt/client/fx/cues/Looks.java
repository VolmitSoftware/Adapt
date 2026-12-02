package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.fx.Palette;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Shared surface looks for effects that used to draw a shape out of particles: a ground wave, a gathering swirl, a
 * shell and a tether. Each also stands alone as an {@code adapt:look/*} cue whose length is its {@code ticks} argument.
 */
public final class Looks {
    public static final Id WAVE = Id.adapt("look/wave");
    public static final Id GATHER = Id.adapt("look/gather");
    public static final Id SHELL = Id.adapt("look/shell");
    public static final Id TETHER = Id.adapt("look/tether");
    private static final Id WAVE_TEXTURE = Shells.texture("wave");
    private static final Id SWIRL_TEXTURE = Shells.texture("swirl");
    private static final Id TETHER_TEXTURE = Shells.texture("tether");
    private static final Id VEIL_TEXTURE = Shells.texture("veil");
    private static final Id EDGE_TEXTURE = Shells.texture("edge_ring");
    private static final int WHITE = 0xFFFFFF;

    private Looks() {
    }

    static void register() {
        look(WAVE, Looks::waveCue);
        look(GATHER, Looks::gatherCue);
        look(SHELL, Looks::shellCue);
        look(TETHER, Looks::tetherCue);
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

    /** The cue's {@code color}, else its skill's colour, else white. */
    static int tint(CueKit k) {
        Rgb color = k.color("color", null);
        if (color == null && k.skill() != null) {
            color = Palette.color(k.skill());
        }
        return color == null ? WHITE : color.packed();
    }

    /** Fades in over {@code in} ticks and out over the last {@code out} of the cue's life. */
    static double strength(CueKit k, double in, double out) {
        return Math.min(Shells.ease((k.age() + 1.0D) / in), Shells.ease((k.lifetime() - k.age()) / out));
    }

    /** A band of kicked-up light lying on the ground whose leading edge sits at {@code radius}. */
    static void wave(CueKit k, int slot, Vec3 center, double radius, double width, double strength, int tint) {
        double outer = Math.max(0.1D, radius);
        double inner = Math.max(0.02D, outer - Math.max(0.1D, width));
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * outer / 2.0D));
        k.mesh(slot, WorldMeshes.disc(WAVE_TEXTURE, center.add(0.0D, 0.06D, 0.0D), inner, outer)
                .segments(Math.max(24, Math.min(96, tiles * 8))).repeat(tiles).tint(tint).alpha(strength));
    }

    /**
     * Ribbons of light rising round {@code base} to {@code height}, closing to {@code radius}; an inner ribbon turns
     * against the outer one.
     */
    static void swirl(CueKit k, int slot, Vec3 base, double radius, double height, double spin, double strength, int tint) {
        double r = Math.max(0.12D, radius);
        double[] heights = {height, height * 0.5D, 0.0D};
        k.mesh(slot, WorldMeshes.lathe(SWIRL_TEXTURE, base, new double[]{r * 0.8D, r, r * 0.9D}, heights).segments(32)
                .repeat(3.0D).rows(0.0D, Math.max(1.0D, height / 1.5D)).scroll(spin, -spin * 0.5D).fades(0.0D, 1.0D, 0.7D)
                .tint(tint).alpha(strength));
        k.mesh(slot + 1, WorldMeshes.lathe(SWIRL_TEXTURE, base, new double[]{r * 0.55D, r * 0.7D, r * 0.6D}, heights)
                .segments(24).repeat(2.0D).rows(0.0D, Math.max(1.0D, height / 1.5D)).scroll(-spin * 1.3D, spin * 0.4D)
                .fades(0.0D, 0.8D, 0.4D).tint(tint).alpha(strength * 0.45D));
    }

    /** {@link #swirl} closing from {@code radius} to a quarter of it over the cue's life, fading in and out. */
    static void gather(CueKit k, int slot, Vec3 base, double radius, double height, int tint) {
        double close = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double r = radius * (1.0D - 0.75D * close) + 0.1D;
        double strength = strength(k, 2.0D, Math.max(2.0D, k.lifetime() * 0.4D));
        swirl(k, slot, base, r, height, k.age() * 0.06D, strength, tint);
        wave(k, slot + 2, base, r + 0.2D, 0.3D, strength * 0.8D, tint);
    }

    /** {@link #wave} running from {@code from} to {@code to} over the cue's life and fading as it goes. */
    static void wave(CueKit k, int slot, Vec3 center, double from, double to, int tint) {
        double progress = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double width = Math.min(0.9D, 0.25D + Math.abs(to - from) * 0.15D);
        wave(k, slot, center, from + (to - from) * progress, width, strength(k, 2.0D, Math.max(2.0D, k.lifetime() * 0.5D)), tint);
    }

    /**
     * {@link #wave} running from {@code from} to {@code to} between ticks {@code start} and {@code end}, then fading out
     * over {@code fade} more ticks.
     */
    static void wave(CueKit k, int slot, Vec3 center, double from, double to, int start, int end, int fade, int tint) {
        int age = k.age();
        if (age < start || age > end + fade) {
            return;
        }
        double progress = Shells.ease((age - start + 1.0D) / Math.max(1, end - start + 1));
        double strength = Math.min(Shells.ease((age - start + 1.0D) / 2.0D), Shells.ease((end + fade - age) / (double) Math.max(1, fade)));
        double width = Math.min(0.9D, 0.25D + Math.abs(to - from) * 0.15D);
        wave(k, slot, center, from + (to - from) * progress, width, strength, tint);
    }

    /** A glassy skin round {@code center}: the upper half standing on it with {@code dome}, else a whole sphere. */
    static void shell(CueKit k, int slot, Vec3 center, double radius, boolean dome, double strength, int tint) {
        double r = Math.max(0.2D, radius);
        WorldMeshes.Mesh skin = dome ? Shells.dome(VEIL_TEXTURE, center, r) : Shells.sphere(VEIL_TEXTURE, center, r);
        k.mesh(slot, skin.turn(k.age() * 0.02D).tint(tint).alpha(0.85D * strength));
        if (dome) {
            k.mesh(slot + 1, Shells.ring(EDGE_TEXTURE, center.add(0.0D, 0.05D, 0.0D), r).tint(tint).alpha(strength));
        }
    }

    /** A twisted cord of light from {@code from} to {@code to}, {@code width} thick, its strands running along it. */
    static void tether(CueKit k, int slot, Vec3 from, Vec3 to, double width, double strength, int tint) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.05D) {
            return;
        }
        double w = Math.max(0.02D, width);
        k.mesh(slot, WorldMeshes.lathe(TETHER_TEXTURE, from, new double[]{w, w}, new double[]{length, 0.0D}).axis(span)
                .segments(6).rows(0.0D, Math.max(1.0D, length / (w * 8.0D))).scroll(0.0D, k.age() * 0.15D).tint(tint)
                .alpha(strength));
    }

    private static void waveCue(CueKit k) {
        wave(k, 0, k.anchor(), k.number("from", 0.3D), k.number("radius", 2.0D), tint(k));
    }

    private static void gatherCue(CueKit k) {
        gather(k, 0, k.anchor(), k.number("radius", 0.8D), k.number("height", 1.6D), tint(k));
    }

    private static void shellCue(CueKit k) {
        double radius = k.number("radius", 1.0D);
        double grow = Shells.ease((k.age() + 1.0D) / 4.0D);
        double r = radius * (0.35D + 0.65D * grow);
        shell(k, 0, k.anchor(), r, k.flag("dome"), strength(k, 3.0D, Math.max(4.0D, k.lifetime() * 0.4D)), tint(k));
    }

    private static void tetherCue(CueKit k) {
        Vec3 source = k.entity("source");
        Vec3 from = source == null ? k.anchor() : source.add(0.0D, k.number("source_lift", 1.0D), 0.0D);
        Vec3 target = k.entity("target");
        Vec3 to = target == null ? k.vector("to", from) : target.add(0.0D, k.number("target_lift", 1.0D), 0.0D);
        double reach = Shells.ease((k.age() + 1.0D) / 3.0D);
        Vec3 end = from.add(to.subtract(from).multiply(reach));
        tether(k, 0, from, end, k.number("width", 0.06D), strength(k, 2.0D, 4.0D), tint(k));
    }
}
