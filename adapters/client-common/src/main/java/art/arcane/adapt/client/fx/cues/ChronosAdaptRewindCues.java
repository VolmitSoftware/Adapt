package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos's cues for going back: rewinds, recalls, echoes and afterimages along a path. */
final class ChronosAdaptRewindCues {
    private static final Rgb ASH = Rgb.of(0x6E6455);
    private static final Rgb TRACE = Rgb.of(0xE2C478);

    private ChronosAdaptRewindCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rewind", 2, ChronosAdaptRewindCues::rewind);
        cues.cue("rewind_arrive", 3, ChronosAdaptRewindCues::rewindArrive);
        cues.cue("rewind_fizzle", 1, ChronosAdaptRewindCues::rewindFizzle);
        cues.cue("rewind_mark", 10, ChronosAdaptRewindCues::rewindMark);
        cues.cue("rewind_trace", 1, ChronosAdaptRewindCues::rewindTrace);
        cues.cue("recall", 2, ChronosAdaptRewindCues::recall);
        cues.cue("recall_blink", 100, ChronosAdaptRewindCues::recallBlink);
        cues.cue("rewound_companion", 4, ChronosAdaptRewindCues::rewoundCompanion);
        cues.cue("echo", 2, ChronosAdaptRewindCues::echo);
        cues.cue("echo_trail", 4, ChronosAdaptRewindCues::echoTrail);
        cues.cue("echo_strike", 3, ChronosAdaptRewindCues::echoStrike);
        cues.cue("dejavu", 3, ChronosAdaptRewindCues::dejavu);
    }

    /**
     * The snap back: sand runs along the path to the marked moment and a small ring closes where the player leaves.
     * The rewinding player's own copy is anchored at the feet and skips the path, which would run through the camera.
     */
    private static void rewind(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        boolean self = k.firstPersonActor();
        if (k.at(0)) {
            if (!self && path.lengthSquared() > 1.0E-4D) {
                Vec3 ground = new Vec3(0.0D, -0.4D, 0.0D);
                k.line(k.brush(ChronosArt.SAND), from.add(ground), from.add(path).add(ground), 6, Vec3.ZERO);
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(1)) {
            ChronosArt.closing(k, from.add(0.0D, self ? 0.1D : -0.8D, 0.0D), 0.45D, 6, 0.05D);
        }
    }

    /** Landing in the past: a ring closes at the feet and a faint afterimage stands there, for onlookers only. */
    private static void rewindArrive(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.9D);
        }
        if (k.firstPersonActor()) {
            return;
        }
        if (k.at(0)) {
            ChronosArt.closing(k, center.add(0.0D, -0.9D, 0.0D), 0.6D, 8, 0.06D);
        }
        if (k.at(2)) {
            ChronosArt.ghost(k, center.add(0.0D, -0.9D, 0.0D), 1.8D, 3, new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    /** A rewind with nothing to go back to: a little ash falls and a dull tick. */
    private static void rewindFizzle(CueKit k) {
        Vec3 center = k.anchor();
        CueKit.Brush ash = k.dust(ASH, 0.8F);
        int total = k.count(3);
        for (int mote = 0; mote < total; mote++) {
            k.point(ash, center.add(k.gauss(0.15D), k.gauss(0.15D), k.gauss(0.15D)), new Vec3(0.0D, -0.02D, 0.0D));
        }
        k.sound("minecraft:block.note_block.hat", 0.35D, 0.6D);
    }

    /**
     * One step of the modded Rewind running back along its way: small sand-coloured motes left where the player passed.
     * The rewinding player sees only the one at the feet, out of the camera.
     */
    private static void rewindTrace(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        CueKit.Brush mote = k.dust(TRACE, 0.7F);
        Vec3 drift = new Vec3(0.0D, 0.004D, 0.0D);
        k.point(mote, k.anchor().add(0.0D, 0.1D, 0.0D), drift);
        if (!k.firstPersonActor()) {
            k.point(mote, k.anchor().add(0.0D, 0.9D, 0.0D), drift);
        }
    }

    /** The marked moment: a faint standing afterimage where the player will come back to. */
    private static void rewindMark(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 rise = new Vec3(0.0D, 0.006D, 0.0D);
        if (k.at(0)) {
            ChronosArt.ghost(k, feet, 1.8D, 6, rise);
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 1.6D);
        }
        if (k.at(8)) {
            ChronosArt.ghost(k, feet, 1.8D, 3, rise);
        }
    }

    /** Instant Recall: afterimages along the recorded way collapse toward the arrival and a ring closes there. */
    private static void recall(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            if (path.lengthSquared() > 1.0E-4D) {
                ChronosArt.rewindTrail(k, from.add(path), from, 8, Math.min(0.3D, path.length() / 10.0D));
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
        }
        if (k.at(1)) {
            ChronosArt.closing(k, from.add(0.0D, 1.0D, 0.0D), 0.7D, 10, 0.1D);
        }
    }

    /** Recall the Blink: a thin tear stands at the departure point while the way back is open. */
    private static void recallBlink(CueKit k) {
        int window = (int) Math.max(10.0D, Math.min(k.lifetime(), k.number("ticks", 60.0D)));
        if (k.age() >= window) {
            return;
        }
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.3D, 1.4D);
        }
        if (k.every(10)) {
            double left = 1.0D - (double) k.age() / window;
            k.line(k.brush("adapt:tear_edge"), feet, feet.add(0.0D, 1.6D, 0.0D), (int) Math.max(2L, Math.round(6.0D * left)),
                    new Vec3(0.0D, 0.004D, 0.0D));
        }
    }

    /** Rewound Companion: a streak runs back along the pet's way and a ring closes where it is put. */
    private static void rewoundCompanion(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            if (path.lengthSquared() > 1.0E-4D) {
                k.line(k.brush(ChronosArt.STREAK), from, from.add(path), 8, path.normalize().multiply(0.3D));
            }
            k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.2D);
        }
        if (k.at(3)) {
            ChronosArt.closing(k, from.add(path).add(0.0D, 0.1D, 0.0D), 0.5D, 8, 0.06D);
        }
    }

    /** Temporal Echo: afterimages run out along the first flight as the duplicate leaves. */
    private static void echo(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.35D);
        }
        if (k.at(1) && path.lengthSquared() > 1.0E-4D) {
            k.line(ChronosArt.sprite(k, ChronosArt.GHOST), from, from.add(path), 6, path.normalize().multiply(0.08D));
        }
    }

    /** The echo projectile's wake: a sparse afterimage left behind it. */
    private static void echoTrail(CueKit k) {
        if (k.every(3)) {
            k.point(ChronosArt.sprite(k, ChronosArt.GHOST), k.anchor(), k.motion().multiply(-0.15D));
        }
    }

    /** Echo Strike: an afterimage blade sweeps through the target and the hit rings out. */
    private static void echoStrike(CueKit k) {
        Vec3 center = k.anchor();
        if (k.during(0, 1)) {
            ChronosArt.sweep(k, ChronosArt.sprite(k, ChronosArt.GHOST), center, 1.0D, -100.0D + 80.0D * k.age(), 80.0D, 6, 0.12D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.6D);
        }
        if (k.at(2)) {
            ChronosArt.pulse(k, center, 0.4D, 8, 0.1D);
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.4D);
        }
    }

    /** Deja Vu: two afterimages either side slide together into one. */
    private static void dejavu(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            Vec3 side = CueKit.side(k.heading());
            CueKit.Brush ghost = ChronosArt.sprite(k, ChronosArt.GHOST);
            k.point(ghost, center.add(side.multiply(0.3D)), side.multiply(-0.05D));
            k.point(ghost, center.add(side.multiply(-0.3D)), side.multiply(0.05D));
            k.sound("minecraft:entity.illusioner.mirror_move", 0.3D, 1.2D);
        }
        if (k.at(2)) {
            ChronosArt.closing(k, center, 0.4D, 6, 0.04D);
        }
    }
}
