package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.TimeThreads.HONEY;
import static art.arcane.adapt.client.fx.cues.TimeThreads.ICE;
import static art.arcane.adapt.client.fx.cues.TimeThreads.draw;

/** The coded cues of the pair abilities Chronos leads; holds and rewinds live in their own classes. */
final class ChronosPairCues {
    private static final Rgb VERDIGRIS = Rgb.of(0x4FA88E);

    private ChronosPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("borrowed_airtime", 1, ChronosPairCues::borrowedAirtime);
        cues.cue("borrowed_breath", 1, ChronosPairCues::borrowedBreath);
        cues.cue("escape_hour", 1, ChronosPairCues::escapeHour);
        cues.cue("guarded_debt", 1, ChronosPairCues::guardedDebt);
        cues.cue("hourglass_shelter", 1, ChronosPairCues::hourglassShelter);
        cues.cue("last_second_parry", 1, ChronosPairCues::lastSecondParry);
        cues.cue("patina_clock", 1, ChronosPairCues::patinaClock);
        cues.cue("petrified_bark", 1, ChronosPairCues::petrifiedBark);
        cues.cue("petrified_bark_sunder", 1, ChronosPairCues::petrifiedBarkSunder);
        cues.cue("punch_interest", 1, ChronosPairCues::punchInterest);
        ChronosPairHoldCues.register(cues);
        ChronosUndoPairCues.register(cues);
    }

    /** A tuft of sand tries to fall, then catches and springs up. */
    static void borrowedAirtime(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.5, 8, 0.044, -6,1,-1, -7,-3,-3, -4,-4,-5, -2,-2,-5, 3,2,-7);
        k.sound("minecraft:block.note_block.hat", 0.5D, 1.6D);
    }

    /** A single breath breaks into two bubbles on the way up. */
    private static void borrowedBreath(CueKit k) {
        k.point(k.brush("minecraft:bubble"), k.at(0.07, 0.02, 0), new Vec3(0.01, 0.05, 0));
        k.point(k.brush("minecraft:bubble"), k.at(-0.05, -0.11, 0.03), new Vec3(-0.02, 0.03, 0));
        k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.3D);
    }

    /** A train of grit whips off one heel and skitters to a stop. */
    private static void escapeHour(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.75, 6, 0.06, 1,1,2, 3,2,-3, 2,1,-11, -4,1,-18, -7,3,-21);
        k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.4D);
        k.sound("minecraft:block.sand.step", 0.4D, 1.2D);
    }

    /** A fold catches the blow and slips inward. */
    private static void guardedDebt(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.54, 7, 0.052, -3,3,12, 1,1,7, 4,2,6, 3,-3,4, 1,-4,1);
        k.sound("minecraft:block.sand.break", 0.4D, 1.4D);
    }

    /** Two loose curtains of warm light rise from opposite edges and fold overhead. */
    private static void hourglassShelter(CueKit k) {
        double r = Math.clamp(k.number("radius", 2), 0.35, 5);
        draw(k, k.anchor(), HONEY, r, 15, 0.084, -9,-4,-2, -10,0,-1, -9,4,2, -6,7,2, -1,9,0, 3,8,-3);
        draw(k, k.anchor(), ICE, r, 18, 0.063, 8,-4,3, 10,2,0, 7,7,-3, 1,9,-1, -2,8,2);
        k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.6D);
        k.sound("minecraft:block.stone.place", 0.7D, 0.7D);
    }

    /** A short ricochet at the guard marks the riposte window. */
    static void lastSecondParry(CueKit k) {
        draw(k, k.anchor(), ICE, 0.6, 5, 0.079, -6,3,9, 0,0,0, 2,3,3, 9,6,5);
        k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
    }

    /** Oxidation creeps in from a corner and forks at a pit. */
    private static void patinaClock(CueKit k) {
        draw(k, k.anchor(), VERDIGRIS.packed(), 0.46, 15, 0.055, -10,0,8, -4,0,6, -3,0,1, 3,0,-2, 6,0,-8);
        draw(k, k.anchor(), 0x87CEB0, 0.46, 19, 0.034, -10,0,8, -4,0,6, -3,0,1, -6,0,-5, -5,0,-9);
        k.sound("minecraft:block.copper.place", 0.4D, 0.7D);
    }

    /** A hard seam runs against the grain of the bark layer. */
    private static void petrifiedBark(CueKit k) {
        draw(k, k.anchor(), 0xB39972, 0.52, 10, 0.038, 5,-7,4, 6,-2,3, 5,1,5, 6,4,4, 3,7,6);
        k.sound("minecraft:block.wood.place", 0.7D, 0.6D);
        k.sound("minecraft:block.stone.place", 0.5D, 0.8D);
    }

    /** Petrified Bark's sunder: bark chips burst off the struck enemy. */
    private static void petrifiedBarkSunder(CueKit k) {
        k.scatter(k.brush("adapt:bark"), k.anchor(), 5, 0.2D, 0.1D);
        k.sound("minecraft:block.deepslate.hit", 0.5D, 0.8D);
    }

    /** A compact strike flicks back into the fist with a smaller second beat. */
    private static void punchInterest(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.46, 7, 0.064, 0,0,-7, -1,0,2, 2,2,-2, 2,2,-2, 5,3,4);
        k.sound("minecraft:block.sand.break", 0.6D, 1.3D);
    }
}
