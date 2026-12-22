package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Chronos: Echo Dig's brass dial on the next face and the chips it throws when the echo lands, Still
 * Earth's frozen dials along the slam and on each creature it stops, and Deep Time's hourglass in the digger's own view.
 * Soil carries the action, brass the result.
 */
final class ExcavationChronosCues {
    static final int ECHO_TICKS = 28;
    static final int ECHO_MAX_DELAY = 20;
    static final int ECHO_CHIP_TICKS = 8;
    static final int STILL_TICKS = 64;
    static final int STILL_LINE_TICKS = 16;
    static final int TIME_TICKS = 14;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final double LINE_STEP = 2.0D;
    private static final double MOB_HAND_TURN = 6.0D;

    private ExcavationChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("echo_dig", ECHO_TICKS, ExcavationChronosCues::echoDig);
        cues.cue("still_earth", STILL_TICKS, ExcavationChronosCues::stillEarth);
        cues.cue("deep_time", TIME_TICKS, ExcavationChronosCues::deepTime);
    }

    /**
     * Echo Dig. The next face: a brass dial lies on it for the delay, with a low tick that climbs with each echo. Then the
     * echo lands and soil of the dug block bursts off the face, one clod more for every cell it took.
     */
    static void echoDig(CueKit k) {
        int ticks = Math.max(1, Math.min(ECHO_MAX_DELAY, k.integer("ticks", 10)));
        int echo = Math.max(1, Math.min(3, k.integer("echo", 1)));
        int cells = Math.max(1, Math.min(9, k.integer("cells", 1)));
        Id block = k.id("block", DIRT);
        Vec3 direction = k.vector("direction", Vec3.ZERO);
        Vec3 face = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.5D, 0.5D + 0.1D * echo);
        }
        if (k.age() < ticks) {
            double radius = 0.5D + 0.04D * cells;
            ChronosArt.heldDial(k, 0, face.add(0.0D, -0.45D, 0.0D), radius, k.envelope(3, 5));
            return;
        }
        int since = k.age() - ticks;
        if (since < ECHO_CHIP_TICKS) {
            Vec3 out = direction.lengthSquared() < 1.0E-6D ? Vec3.UP : direction.multiply(-1.0D).add(0.0D, 0.3D, 0.0D);
            TradeArt.chipsOut(k, 1, face, out, block, TradeArt.Chips.settle(2 + Math.min(4, cells), 0.14D, 0.14D,
                    k.ground().y()).size(0.08D, 0.14D), since, ECHO_CHIP_TICKS);
        }
    }

    /**
     * Still Earth. On a creature the slam stopped: a pale dial lies at its feet with brass hands that creep, for as long as
     * it is held. Along the slam: a chime, then dials set in the ground every two blocks, brighter the more it caught, and
     * a pair of hands at the far end where shots hang.
     */
    static void stillEarth(CueKit k) {
        int ticks = Math.max(1, Math.min(STILL_TICKS - 1, k.integer("ticks", 30)));
        if (k.flag("mob")) {
            if (k.age() >= ticks) {
                return;
            }
            double hold = k.envelope(4, 6);
            ChronosArt.heldDial(k, 0, k.anchor(), 0.7D, 0.6D * hold);
            ChronosArt.hands(k, k.anchor().add(0.0D, 0.05D, 0.0D), 0.5D, 2, k.age() * MOB_HAND_TURN);
            return;
        }
        Vec3 heading = k.heading();
        int length = Math.max(1, Math.min(24, k.integer("length", 6)));
        int hits = Math.max(0, k.integer("hits", 0));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.8D, 0.8D);
        }
        if (k.age() >= STILL_LINE_TICKS) {
            return;
        }
        double fade = Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((STILL_LINE_TICKS - k.age()) / 6.0D));
        double strength = fade * (0.5D + 0.1D * Math.min(5, hits));
        int dials = (int) Math.max(1L, Math.round(length / LINE_STEP));
        for (int index = 0; index < dials; index++) {
            ChronosArt.heldDial(k, index, ground.add(heading.multiply((index + 0.5D) * LINE_STEP)), 0.8D, strength);
        }
        if (k.flag("held")) {
            ChronosArt.hands(k, ground.add(heading.multiply(length)).add(0.0D, 0.8D, 0.0D), 0.5D, 2, k.age() * MOB_HAND_TURN);
        }
    }

    /**
     * Deep Time. In the digger's own view: a small brass hourglass hangs ahead of the hand and sand runs through it, one
     * trickle for each tool the step wound back, with a soft chime as it turns.
     */
    static void deepTime(CueKit k) {
        Vec3 center = k.at(0.0D, 1.3D, 0.0D).add(k.heading().multiply(0.7D));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.2D);
        }
        ChronosArt.hourglass(k, center, Vec3.UP, 0.16D, 0.09D);
        int trickles = (k.flag("chance") ? 1 : 0) + (k.flag("shard") ? 1 : 0) + (k.flag("bottle") ? 1 : 0);
        if (k.every(3)) {
            ChronosArt.sandFall(k, center, 1 + trickles, 0.04D);
        }
    }
}
