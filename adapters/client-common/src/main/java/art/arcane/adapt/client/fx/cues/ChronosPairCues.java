package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;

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

    /** Borrowed Airtime: a ring of sand under the feet as the charge is spent or refilled; the HUD shows the charge. */
    private static void borrowedAirtime(CueKit k) {
        ChronosArt.sandRing(k, k.at(0.0D, 0.03D, 0.0D), 0.35D, 0.08D);
        k.sound("minecraft:block.note_block.hat", 0.5D, 1.6D);
    }

    /** Borrowed Breath: a bubble pop; the HUD hourglass shows the borrowed air. */
    private static void borrowedBreath(CueKit k) {
        k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.3D);
    }

    /** Escape Hour: sand bursts out from the feet as the player breaks into a sprint. */
    private static void escapeHour(CueKit k) {
        ChronosArt.sandRing(k, k.at(0.0D, 0.03D, 0.0D), 0.45D, 0.13D);
        k.scatter(k.brush(ChronosArt.SAND), k.at(0.0D, 0.2D, 0.0D), 3, 0.3D, 0.04D);
        k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.4D);
        k.sound("minecraft:block.sand.step", 0.4D, 1.2D);
    }

    /** Guarded Debt: the blocked hit's share goes to the debt with a sand break; the HUD shows what is owed. */
    private static void guardedDebt(CueKit k) {
        k.sound("minecraft:block.sand.break", 0.4D, 1.4D);
    }

    /** Hourglass Shelter: one ring marks the shelter's wall at the floor as it locks. */
    private static void hourglassShelter(CueKit k) {
        ChronosArt.dial(k, k.at(0.0D, -0.9D, 0.0D), k.number("radius", 2.0D), 0.0D);
        k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.6D);
        k.sound("minecraft:block.stone.place", 0.7D, 0.7D);
    }

    /** Last Second Parry: a burst of ticks off the guard; the blade glint and HUD show the riposte window. */
    private static void lastSecondParry(CueKit k) {
        k.scatter(ChronosArt.sprite(k, ChronosArt.TICK), k.anchor(), 6, 0.3D, 0.0D);
        k.sound("minecraft:item.shield.block", 0.5D, 1.6D);
    }

    /** Patina Clock: a verdigris ring creeps out across the block's top. */
    private static void patinaClock(CueKit k) {
        MeshArt.ring(k, MeshArt.BAND, k.at(0.0D, 0.0D, 0.0D), 0.3D, 0.02D, 0.12D, 14, VERDIGRIS.packed());
        k.sound("minecraft:block.copper.place", 0.4D, 0.7D);
    }

    /** Petrified Bark: the bark layer shows the plating; this is its sound. */
    private static void petrifiedBark(CueKit k) {
        k.sound("minecraft:block.wood.place", 0.7D, 0.6D);
        k.sound("minecraft:block.stone.place", 0.5D, 0.8D);
    }

    /** Petrified Bark's sunder: bark chips burst off the struck enemy. */
    private static void petrifiedBarkSunder(CueKit k) {
        k.scatter(k.brush("adapt:bark"), k.anchor(), 5, 0.2D, 0.1D);
        k.sound("minecraft:block.deepslate.hit", 0.5D, 0.8D);
    }

    /** Punch Interest: a sand break off the fist. */
    private static void punchInterest(CueKit k) {
        k.sound("minecraft:block.sand.break", 0.6D, 1.3D);
    }
}
