package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos pair cues that run something backward: replayed paths, recalled mobs and gear put back the way it was. */
final class ChronosUndoPairCues {
    private ChronosUndoPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("back_to_the_wound", 5, ChronosUndoPairCues::backToTheWound);
        cues.cue("echoed_deaths", 1, ChronosUndoPairCues::echoedDeaths);
        cues.cue("mended_moment", 1, ChronosUndoPairCues::mendedMoment);
        cues.cue("recall_grip", 4, ChronosUndoPairCues::recallGrip);
        cues.cue("recall_roster", 6, ChronosUndoPairCues::recallRoster);
        cues.cue("rewound_stride", 1, ChronosUndoPairCues::rewoundStride);
        cues.cue("rewound_throw", 1, ChronosUndoPairCues::rewoundThrow);
        cues.cue("second_look", 1, ChronosUndoPairCues::secondLook);
        cues.cue("unworn_gear", 1, ChronosUndoPairCues::unwornGear);
        cues.cue("unworn_shield", 1, ChronosUndoPairCues::unwornShield);
    }

    /** Back to the Wound: afterimages run back along the mob's path and a ring sets at the wound. */
    private static void backToTheWound(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 wound = from.add(ChronosArt.path(k));
        if (k.at(0)) {
            ChronosArt.rewindTrail(k, wound, from, 6, 0.06D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
        }
        if (k.at(4)) {
            k.ring(ChronosArt.sprite(k, ChronosArt.RING), wound.add(0.0D, 0.05D, 0.0D), 0.45D, 8, 0.0D, 0.0D);
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.8D);
        }
    }

    /** Echoed Deaths: the replayed corpse goes off in a burst of sand with a ring over the ground. */
    private static void echoedDeaths(CueKit k) {
        k.sphere(k.brush(ChronosArt.SAND), k.at(0.0D, 0.3D, 0.0D), 0.2D, 10, 0.15D, false);
        k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), 1.0D, 12, 0.05D, 0.0D);
        k.sound("minecraft:entity.generic.explode", 0.45D, 1.6D);
    }

    /** Mended Moment: the repair's sound; the shimmer layer shows it. */
    private static void mendedMoment(CueKit k) {
        k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.9D);
        k.sound("minecraft:block.anvil.use", 0.3D, 1.6D);
    }

    /** Recall Grip: a streak runs along the way the mob is pulled and sand falls where it arrives. */
    private static void recallGrip(CueKit k) {
        Vec3 path = ChronosArt.path(k);
        Vec3 end = k.anchor().add(path);
        if (k.at(0)) {
            Vec3 along = path.lengthSquared() < 1.0E-6D ? Vec3.ZERO : path.normalize().multiply(0.3D);
            k.line(k.brush(ChronosArt.STREAK), k.anchor(), end, 8, along);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(3)) {
            k.scatter(k.brush(ChronosArt.SAND), end, 6, 0.2D, 0.03D);
        }
    }

    /**
     * Recall Roster: rune rings climb the golem as far as its restored health ({@code health}, 0 to 1).
     */
    private static void recallRoster(CueKit k) {
        double health = Math.max(0.0D, Math.min(1.0D, k.number("health", 1.0D)));
        int rings = Math.max(1, (int) Math.ceil(5.0D * health));
        if (k.age() < rings) {
            k.ring(ChronosArt.sprite(k, ChronosArt.RUNE), k.at(0.0D, -0.9D + k.age() * 0.4D, 0.0D), 0.55D, 8, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.5D, 1.4D);
        }
    }

    /** Rewound Stride: a ring of streaks pulls in on the feet as the run-up comes back. */
    private static void rewoundStride(CueKit k) {
        k.ring(k.brush(ChronosArt.STREAK), k.at(0.0D, 0.1D, 0.0D), 1.0D, 10, -0.15D, 0.0D);
        k.sound("minecraft:entity.breeze.slide", 0.5D, 1.3D);
    }

    /** Rewound Throw: the axe's return sound; it flies back as an item. */
    private static void rewoundThrow(CueKit k) {
        k.sound("minecraft:item.trident.return", 0.6D, 1.3D);
    }

    /** Second Look: one rune ring marks the searched circle; the outlines show what it found. */
    private static void secondLook(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.RUNE), k.at(0.0D, 0.2D, 0.0D), 2.5D, 16, 0.0D, 0.0D);
        k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
    }

    /** Unworn Gear: the restore sound; the piece flies back as an item. */
    private static void unwornGear(CueKit k) {
        k.sound("minecraft:block.smithing_table.use", 0.4D, 1.4D);
    }

    /** Unworn Shield: a chime as the shield's wear is put back. */
    private static void unwornShield(CueKit k) {
        k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.4D);
    }
}
