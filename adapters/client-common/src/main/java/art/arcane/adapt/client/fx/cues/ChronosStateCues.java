package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Chronos cues drawn as clock faces laid in the world: a dial lying on the ground or a block with hands that sweep,
 * stall or tick backward, and dashed bands that turn round a body.
 */
final class ChronosStateCues {
    private static final double[][] CREST = {{-0.18D, 0.2D}, {0.18D, 0.2D}, {-0.18D, 0.0D}, {0.18D, 0.0D}, {0.0D, -0.25D}};
    static final String DIAL = "adapt:chrono_dial";
    static final String DIAL_SMALL = "adapt:chrono_dial_small";
    static final String HAND = "adapt:chrono_hand";
    static final String HAND_SMALL = "adapt:chrono_hand_small";
    static final String SWEEP = "adapt:chrono_sweep";
    private static final String ENCHANT = "minecraft:enchant";
    private static final String ROD = "minecraft:end_rod";
    /** Half the length of a full hand and of a short one, in blocks. */
    private static final double HAND_REACH = 0.28D;
    private static final double SHORT_REACH = 0.14D;
    private static final double AT_REST = 0.03D;
    private static final int AURA_BEAT = 18;
    /** A client without the dash sprite gets a band of short-lived sparks, redrawn this often at most. */
    private static final String SPARK = "minecraft:electric_spark";
    private static final int FALLBACK_BEAT = 16;

    private ChronosStateCues() {
    }

    static void register(CueSet cues) {
        cues.cue("aura", 12, ChronosStateCues::aura);
        cues.cue("tide_accelerate", 8, ChronosStateCues::tideAccelerate);
        cues.cue("slowed", 8, ChronosStateCues::slowed);
        cues.cue("survival_mark", 26, ChronosStateCues::survivalMark);
        cues.cue("overclock_golem", 1, ChronosStateCues::overclockGolem);
        cues.cue("escape_hour_trail", 1, ChronosStateCues::escapeHourTrail);
        cues.cue("rewind_trail", 10, ChronosStateCues::rewindTrail);
        cues.cue("shield_bubble", 1, ChronosStateCues::shieldBubble);
    }

    /** A hand of {@code brush} on a level face at {@code center}, pointing {@code degrees} round it. */
    static void hand(CueKit k, CueKit.Brush brush, Vec3 center, double reach, double degrees) {
        double angle = Math.toRadians(degrees);
        Vec3 along = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        k.streak(brush, center.add(along.multiply(reach)), along);
    }

    /**
     * A dashed band of short hands round {@code center} in the plane facing {@code normal}, each dash lying along the
     * band; {@code degrees} turns the whole band. Without the dash sprite it is a sparse ring of sparks.
     */
    static void band(CueKit k, Vec3 center, Vec3 normal, double radius, int dashes, double degrees) {
        Vec3 axis = normal.lengthSquared() < 1.0E-9D ? Vec3.UP : normal.normalize();
        Vec3 first = CueKit.side(axis);
        Vec3 second = axis.cross(first).normalize();
        CueKit.Brush dash = k.brush(HAND_SMALL, SPARK);
        if (!k.oriented(dash) && k.age() % FALLBACK_BEAT != 0) {
            return;
        }
        int total = k.count(dashes);
        for (int index = 0; index < total; index++) {
            double angle = Math.toRadians(degrees) + Math.PI * 2.0D * index / total;
            Vec3 spoke = first.multiply(Math.cos(angle)).add(second.multiply(Math.sin(angle)));
            Vec3 along = first.multiply(-Math.sin(angle)).add(second.multiply(Math.cos(angle)));
            k.streak(dash, center.add(spoke.multiply(radius)), along);
        }
    }

    /**
     * Time running fast over a spot: a dial lies on it and one hand whips round a full turn. On an anchor it turns
     * again every beat for as long as the anchor stands.
     */
    static void aura(CueKit k) {
        int beat = k.attached() ? k.age() % AURA_BEAT : k.age();
        boolean wide = k.number("radius", 0.3D) >= 0.5D;
        Vec3 face = k.anchor().add(0.0D, 0.04D, 0.0D);
        if (beat == 0) {
            k.lay(k.brush(wide ? DIAL : DIAL_SMALL, ENCHANT), face, Vec3.UP);
            k.sound("minecraft:block.lever.click", 0.18D, 1.8D);
        }
        if (beat < 6) {
            hand(k, k.brush(wide ? SWEEP : HAND_SMALL, ROD), face, wide ? HAND_REACH : SHORT_REACH, 60.0D * beat);
        }
    }

    /** A tide hurried over a crop: the dial and its whipping hand, and spring water welling up through the face. */
    static void tideAccelerate(CueKit k) {
        Vec3 face = k.anchor().add(0.0D, 0.04D, 0.0D);
        if (k.at(0)) {
            k.lay(k.brush(DIAL_SMALL, ENCHANT), face, Vec3.UP);
        }
        if (k.during(0, 5)) {
            hand(k, k.brush(HAND_SMALL, ROD), face, SHORT_REACH, 60.0D * k.age());
        }
        if (k.at(1) || k.at(4)) {
            CueKit.Brush water = k.brush("adapt:spring", "minecraft:splash");
            int drops = k.count(2);
            for (int drop = 0; drop < drops; drop++) {
                k.point(water, face.add(k.gauss(0.18D), 0.0D, k.gauss(0.18D)), new Vec3(0.0D, 0.06D, 0.0D));
            }
        }
    }

    /** Time dragging on a struck body: a dial under it whose hand ticks backward in three slow steps. */
    static void slowed(CueKit k) {
        Vec3 face = k.anchor();
        if (k.at(0)) {
            k.lay(k.brush(DIAL_SMALL, ENCHANT), face, Vec3.UP);
        }
        if (k.every(3)) {
            hand(k, k.brush(HAND_SMALL, ROD), face, SHORT_REACH, -90.0D - 30.0D * (k.age() / 3));
        }
    }

    /** An hour survived: a dial lies round the feet and its hand strikes the twelve hours once round, with a chime. */
    static void survivalMark(CueKit k) {
        Vec3 face = k.anchor().add(0.0D, -0.95D, 0.0D);
        if (k.at(0)) {
            k.lay(k.brush(DIAL, ENCHANT), face, Vec3.UP);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.5D);
        }
        if (k.at(18)) {
            k.lay(k.brush(DIAL, ENCHANT), face, Vec3.UP);
        }
        if (k.every(2) && k.age() < 24) {
            hand(k, k.brush(HAND, ROD), face, HAND_REACH, -90.0D + 30.0D * (k.age() / 2));
        }
    }

    /** A clocked golem: a dashed band turns fast above its head, filling in as the clock winds up. */
    static void overclockGolem(CueKit k) {
        if (!k.every(3)) {
            return;
        }
        double wound = k.envelope(12, 0);
        band(k, k.anchor().add(0.0D, 3.0D, 0.0D), Vec3.UP, 0.55D, (int) Math.max(2L, Math.round(8.0D * wound)), k.age() * 14.0D);
    }

    /** Escape Hour's borrowed speed: streaks and loose sand stream back along the runner's path; nothing at rest. */
    static void escapeHourTrail(CueKit k) {
        Vec3 motion = k.motion();
        if (motion.lengthSquared() < AT_REST * AT_REST) {
            return;
        }
        Vec3 back = motion.normalize().multiply(-1.0D);
        Vec3 side = CueKit.side(back);
        double strength = k.envelope(6, 0);
        CueKit.Brush sweep = k.brush(SWEEP, ROD).tint(ChronosArt.SHADE);
        int streaks = k.count(2, strength);
        for (int streak = 0; streak < streaks; streak++) {
            Vec3 spot = k.anchor().add(back.multiply(0.5D + k.random().nextDouble() * 0.5D)).add(side.multiply(k.gauss(0.22D)))
                    .add(0.0D, 0.25D + k.random().nextDouble() * 1.1D, 0.0D);
            k.streak(sweep, spot, back);
        }
        if (k.every(2)) {
            ChronosArt.sandFall(k, k.anchor().add(back.multiply(0.4D)).add(0.0D, 0.9D, 0.0D), 1, 0.2D);
        }
    }

    /** The way home after a rewind: a line of streaks runs out from where the player left to where they return, shedding sand. */
    static void rewindTrail(CueKit k) {
        Vec3 path = ChronosArt.path(k);
        double length = path.length();
        if (length < 0.5D) {
            return;
        }
        Vec3 along = path.normalize();
        double from = (double) k.age() / k.lifetime();
        double to = (k.age() + 1.0D) / k.lifetime();
        CueKit.Brush hand = k.brush(HAND, ROD).tint(ChronosArt.SHADE);
        int streaks = k.count((int) Math.max(1L, Math.min(8L, Math.ceil(length * (to - from) / (HAND_REACH * 2.0D)))));
        for (int streak = 0; streak < streaks; streak++) {
            double t = from + (to - from) * (streak + 0.5D) / streaks;
            k.streak(hand, k.anchor().add(path.multiply(t)), along);
        }
        ChronosArt.sandFall(k, k.anchor().add(path.multiply(to)), 1, 0.1D);
    }

    /**
     * A shot caught in the shield's stopped air: a level dashed band closes round it with a small shield crest in glass
     * dust, and a shot the bubble sends back rings a soft shield knock. The bubble's own pulses draw nothing; its
     * stopped air look already stands for as long as the shield holds.
     */
    static void shieldBubble(CueKit k) {
        if (k.flag("release")) {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.3D, 1.3D);
                k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.6F), k.anchor(), 3, 0.15D, 0.02D);
            }
            return;
        }
        double radius = k.number("radius", 1.0D);
        if (radius >= 0.5D) {
            return;
        }
        band(k, k.anchor(), Vec3.UP, Math.max(0.2D, radius), 4, 45.0D);
        if (k.at(0)) {
            Vec3 across = CueKit.side(k.look());
            CueKit.Brush glass = k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F);
            for (double[] mark : CREST) {
                k.point(glass, k.anchor().add(across.multiply(mark[0])).add(0.0D, mark[1], 0.0D), Vec3.ZERO);
            }
        }
    }
}
