package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Kinetics pair cues of the Chronos mutation: Stopped Impact, Aftershock and Recoiled Charge. The lead's white and
 * ember mark the strike, Chronos brass and sand mark the stopped time that follows it.
 */
final class KineticsChronosCues {
    static final int STOP_TICKS = 18;
    static final int THAW_TICKS = 12;
    static final int AFTERSHOCK_TICKS = 18;
    static final int MARK_TICKS = 20;
    static final int REWIND_TICKS = 7;
    private static final int STOP_ROLL = 8;
    private static final int STOP_FADE = 6;
    private static final int HIT_MOTES_MAX = 8;
    private static final int ECHO_AT = 10;
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final int SAND = SkillMaterial.CHRONOS_SAND.packed();
    private static final int IMPACT = SkillMaterial.KINETICS_IMPACT.packed();

    private KineticsChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("stopped_impact", STOP_TICKS, KineticsChronosCues::stoppedImpact);
        cues.cue("stopped_impact_thaw", THAW_TICKS, KineticsChronosCues::stoppedImpactThaw);
        cues.cue("aftershock", AFTERSHOCK_TICKS, KineticsChronosCues::aftershock);
        cues.cue("charge_echo", MARK_TICKS, KineticsChronosCues::chargeEcho);
        cues.cue("charge_rewind", REWIND_TICKS, KineticsChronosCues::chargeRewind);
    }

    /**
     * Stopped Impact, at the struck creature's feet: a pale gold ring rolls out across the crater to the full radius in
     * eight ticks and fades over six more, a kinetic ring ahead of it, two brass clock hands turning over the crater and a
     * clock tick every four ticks while sand grains hang and fall from above.
     */
    static void stoppedImpact(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Looks.wave(k, 0, floor, 0.3D, radius, 0, STOP_ROLL, STOP_FADE, BRASS);
        Looks.wave(k, 1, floor, 0.2D, radius * 0.6D, 0, STOP_ROLL - 2, STOP_FADE, IMPACT);
        ChronosArt.hands(k, floor.add(0.0D, 0.1D, 0.0D), radius * 0.45D, 2, k.age() * 14.0D);
        ChronosArt.clock(k, 4, 0.5D);
        if (k.at(0)) {
            ChronosArt.sandFall(k, k.at(0.0D, 2.2D, 0.0D), 10, radius * 0.4D);
            k.sound("minecraft:block.note_block.hat", 0.8D, 0.7D);
        }
    }

    /**
     * Stopped Impact's thaw, on the freed creature: one low bell and a flash at its middle, with a column of motes
     * rising from its feet, one for each hit it was holding, up to eight.
     */
    static void stoppedImpactThaw(CueKit k) {
        int hits = Math.max(1, Math.min(HIT_MOTES_MAX, k.integer("hits", 1)));
        double height = Math.max(0.6D, k.number("height", 1.8D));
        MotionArt.impact(k, 0, k.at(0.0D, height * 0.5D, 0.0D), 0.9D + 0.08D * hits, 0, 6, IMPACT);
        if (k.age() <= 3) {
            for (int mote = 0; mote < hits; mote++) {
                double rise = height * (mote + 1.0D) / (hits + 1.0D);
                k.point(k.dust(SkillMaterial.KINETICS_IMPACT, 0.9F), k.at(0.0D, rise, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bass", 0.9D, 0.5D);
            k.sound("minecraft:block.bell.use", 0.5D, 0.6D);
        }
    }

    /**
     * Aftershock, at the impact: a clock tick runs under ten ticks of waiting, a pale ghost mace swings down in a
     * brass crescent that lands on tick ten, and there the smash sound comes again pitched up with a fresh ring, a
     * flash and a crack running across the ground.
     */
    static void aftershock(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Vec3 heading = CueKit.flat(k.heading());
        Vec3 side = heading.lengthSquared() < 1.0E-6D ? new Vec3(1.0D, 0.0D, 0.0D) : heading.cross(Vec3.UP).normalize();
        Vec3 swing = heading.add(Vec3.UP.multiply(1.2D)).normalize();
        if (k.age() < ECHO_AT) {
            ChronosArt.clock(k, 3, 0.35D);
        }
        MotionArt.sweep(k, 0, floor.add(0.0D, 1.1D, 0.0D), side, swing, 2.0D, 150.0D, 0.5D, 3, ECHO_AT - 3, BRASS);
        MotionArt.afterimage(k, 2, floor.add(heading.multiply(-1.0D)), Vec3.ZERO, 2, ECHO_AT, SAND);
        Looks.wave(k, 3, floor, 0.3D, radius, ECHO_AT, ECHO_AT + 5, 4, IMPACT);
        MotionArt.crack(k, 4, floor, radius * 0.7D, ECHO_AT, 8, BRASS);
        MotionArt.impact(k, 5, floor.add(0.0D, 0.4D, 0.0D), 1.1D, ECHO_AT, 5, IMPACT);
        if (k.at(ECHO_AT)) {
            k.sound("minecraft:item.mace.smash_ground", 0.7D, 1.4D);
            ChronosArt.chime(k, 0.4D, 1.2D);
        }
    }

    /**
     * Recoiled Charge's mark, at the point the run began: two brass clock hands turning flat on the ground over a small
     * ring that pulses every ten ticks, with a quiet tick, for as long as the rewind stays available.
     */
    static void chargeEcho(CueKit k) {
        Vec3 floor = k.ground().add(0.0D, 0.08D, 0.0D);
        ChronosArt.hands(k, floor, 0.7D, 2, k.age() * 18.0D);
        double pulse = (k.age() % 10) / 10.0D;
        Looks.wave(k, 0, floor, 0.3D + 0.5D * pulse, 0.25D, 1.0D - pulse, BRASS);
        ChronosArt.clock(k, 10, 0.25D);
    }

    /**
     * Recoiled Charge's rewind: figures of the runner stand along the path back, fading toward where the run began, with
     * a brass streak over them, a chorus whoosh pitched down and a low chime.
     */
    static void chargeRewind(CueKit k) {
        Vec3 offset = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 from = k.anchor();
        if (k.at(0)) {
            ChronosArt.rewindTrail(k, from, from.add(offset), 4, 0.15D);
            ChronosArt.streak(k, from.add(0.0D, 0.9D, 0.0D), from.add(offset).add(0.0D, 0.9D, 0.0D));
            k.sound("minecraft:item.chorus_fruit.teleport", 0.5D, 0.6D);
            ChronosArt.chime(k, 0.3D, 0.7D);
        }
    }
}
