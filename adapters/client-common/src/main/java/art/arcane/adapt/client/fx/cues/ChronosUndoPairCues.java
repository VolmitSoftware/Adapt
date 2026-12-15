package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.TimeThreads.HONEY;
import static art.arcane.adapt.client.fx.cues.TimeThreads.ICE;
import static art.arcane.adapt.client.fx.cues.TimeThreads.INK;
import static art.arcane.adapt.client.fx.cues.TimeThreads.draw;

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

    /** A loose stitch tightens across the old wound when the mob arrives. */
    private static void backToTheWound(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 wound = from.add(ChronosArt.path(k));
        if (k.at(0)) {
            ChronosArt.rewindTrail(k, wound, from, 3, 0.06D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
        }
        if (k.at(4)) {
            draw(k, wound, 0xE79985, 0.5, 8, 0.055, -8,3,2, -3,0,4, -5,-2,3, 4,1,4, 2,-2,3, 6,0,0);
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.8D);
        }
    }

    /** A lost breath sinks back into the place the corpse fell. */
    private static void echoedDeaths(CueKit k) {
        draw(k, k.anchor(), INK, 1.15, 15, 0.101, 6,14,-1, -1,11,2, -3,6,0, 3,5,1, 1,2,0, 0,0,0);
        ChronosArt.sandFall(k, k.at(0, 0.45, 0), 3, 0.13);
        k.sound("minecraft:entity.generic.explode", 0.45D, 1.6D);
    }

    /** A single loose strand tucks its cut end in. */
    static void mendedMoment(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.39, 10, 0.033, -7,-2,0, 1,1,2, 5,4,1, 4,5,-1, 1,1,2, 3,-1,1);
        k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.9D);
        k.sound("minecraft:block.anvil.use", 0.3D, 1.6D);
    }

    /** Recall Grip: a streak runs along the way the mob is pulled and sand falls where it arrives. */
    private static void recallGrip(CueKit k) {
        Vec3 path = ChronosArt.path(k);
        Vec3 end = k.anchor().add(path);
        if (k.at(0)) {
            ChronosArt.streak(k, k.anchor(), end);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(3)) {
            k.scatter(k.brush(ChronosArt.SAND), end, 6, 0.2D, 0.03D);
        }
    }

    /** Irregular rivet seams rejoin up to the restored fraction of the golem. */
    private static void recallRoster(CueKit k) {
        double health = Math.max(0.0D, Math.min(1.0D, k.number("health", 1.0D)));
        if (k.at(0)) {
            for (int sign : new int[]{-1, 1}) {
                draw(k, k.at(0.46 * sign, -0.85, 0), HONEY, 1, 11 + sign, 0.054,
                        0,0,2, sign,3,3, -sign,5,4, sign,(int) (6 + health * 6),3, 0,(int) (7 + health * 11),2);
            }
            k.sound("minecraft:entity.iron_golem.repair", 0.5D, 1.4D);
        }
    }

    /** Two footprints gather backwards toward the toes. */
    private static void rewoundStride(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.86, 9, 0.062, -3,1,14, -2,1,9, -3,2,4, -2,1,0);
        draw(k, k.anchor(), ICE, 0.65, 7, 0.048, 4,1,10, 4,2,7, 2,1,1);
        k.sound("minecraft:entity.breeze.slide", 0.5D, 1.3D);
    }

    /** Rewound Throw: the axe's return sound; it flies back as an item. */
    private static void rewoundThrow(CueKit k) {
        k.sound("minecraft:item.trident.return", 0.6D, 1.3D);
    }

    /** A searching glint skips between uneven patches of ground. */
    private static void secondLook(CueKit k) {
        draw(k, k.anchor(), ICE, 1.15, 16, 0.054, -15,1,6, -8,5,9, -3,1,13, 6,4,14, 12,1,11, 18,3,3);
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
