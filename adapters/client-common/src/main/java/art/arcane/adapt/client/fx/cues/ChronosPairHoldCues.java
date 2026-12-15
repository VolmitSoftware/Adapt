package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.TimeThreads.HONEY;
import static art.arcane.adapt.client.fx.cues.TimeThreads.ICE;
import static art.arcane.adapt.client.fx.cues.TimeThreads.INK;
import static art.arcane.adapt.client.fx.cues.TimeThreads.draw;

/** Chronos pair cues that stop something in place: held shots, pinned mobs, frozen water and the fields around them. */
final class ChronosPairHoldCues {
    private static final Rgb BLOOD = Rgb.of(0x8A0F14);
    private static final int TIDE = 0x8FE3F0;

    private ChronosPairHoldCues() {
    }

    static void register(CueSet cues) {
        cues.cue("arrow_stop", 1, ChronosPairHoldCues::arrowStop);
        cues.cue("frozen_prey", 1, ChronosPairHoldCues::frozenPrey);
        cues.cue("hanging_draw", 1, ChronosPairHoldCues::hangingDraw);
        cues.cue("held_bleed", 10, ChronosPairHoldCues::heldBleed);
        cues.cue("held_bleed_release", 1, ChronosPairHoldCues::heldBleedRelease);
        cues.cue("held_combo", 1, ChronosPairHoldCues::heldCombo);
        cues.cue("held_fireballs", 2, ChronosPairHoldCues::heldFireballs);
        cues.cue("lava_hover", 1, ChronosPairHoldCues::lavaHover);
        cues.cue("pearl_stasis", 200, ChronosPairHoldCues::pearlStasis);
        cues.cue("seen_this_shot", 1, ChronosPairHoldCues::seenThisShot);
        cues.cue("shattered_stillness", 2, ChronosPairHoldCues::shatteredStillness);
        cues.cue("stalled_graves", 4, ChronosPairHoldCues::stalledGraves);
        cues.cue("stopped_tide", 1, ChronosPairHoldCues::stoppedTide);
        cues.cue("suspended_smash", 1, ChronosPairHoldCues::suspendedSmash);
    }

    /** A slack catch stretches between the stopped shots. */
    private static void arrowStop(CueKit k) {
        double span = Math.clamp(k.number("radius", 0.4), 0.3, 4);
        draw(k, k.anchor(), ICE, span, 9, 0.048, -9,2,0, -4,1,2, 0,-2,4, 5,-1,1, 9,3,-2);
        k.sound("minecraft:block.amethyst_block.resonate", 0.45D, 1.6D);
    }

    /** Two fine splinters of frost bite down at the pinned target. */
    private static void frozenPrey(CueKit k) {
        draw(k, k.anchor(), ICE, 0.52, 7, 0.07, -11,6,-2, -7,1,0, -8,2,2, -4,-8,4);
        draw(k, k.anchor(), 0x88C9E0, 0.48, 9, 0.05, 8,3,1, 5,-2,4, 7,-1,3, 4,-6,1);
        k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.4D);
    }

    /** A bent bowstring springs past the grip and snaps back. */
    private static void hangingDraw(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.46, 6, 0.04, 0,9,0, 1,1,-5, 1,0,6, 0,-2,1, 0,-8,0);
        k.sound("minecraft:entity.arrow.shoot", 0.4D, 1.6D);
    }

    /** One hanging drop for every stored pulse, suspended in uneven strands. */
    private static void heldBleed(CueKit k) {
        if (!k.every(10)) {
            return;
        }
        Vec3 center = k.anchor();
        int drops = Math.max(1, Math.min(16, k.integer("count", 1)));
        double radius = k.number("radius", 0.4D);
        CueKit.Brush mote = k.brush("adapt:blood_mote");
        for (int drop = 0; drop < drops; drop++) {
            double x = (drop % 3 - 1) * radius * 0.72;
            double y = (drop % 3 == 1 ? 0.17 : 0.07) - (drop / 3) * 0.16;
            k.point(mote, center.add(x, y, radius * (0.6 + 0.1 * (drop % 4))), Vec3.ZERO);
        }
    }

    /** Held Bleed's release: the stored blood bursts from the mob with the damage. */
    private static void heldBleedRelease(CueKit k) {
        int drops = Math.max(4, Math.min(12, k.integer("count", 1)));
        k.scatter(k.dust(BLOOD, 0.9F), k.anchor(), drops, 0.35D, 0.06D);
        k.sound("minecraft:block.amethyst_block.break", 0.5D, 0.6D);
    }

    /** A brief hesitation midway through a punch. */
    private static void heldCombo(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.34, 6, 0.055, 2,0,-9, 2,2,-4, 2,2,-4, 1,3,-2);
        k.sound("minecraft:block.note_block.hat", 0.45D, 0.8D);
    }

    /** The hot wake folds over the fireball like a snuffed flame. */
    static void heldFireballs(CueKit k) {
        if (k.at(0)) {
            draw(k, k.anchor(), 0xFF9346, 0.74, 9, 0.11, -6,4,-9, -4,8,-3, 3,6,4, 4,2,3, 2,1,1);
            draw(k, k.anchor(), 0xB6A8A2, 0.6, 12, 0.048, 0,0,0, -2,6,1, 1,10,2, -1,13,2);
            k.sound("minecraft:block.glass.place", 0.5D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
        }
    }

    /** Two licks of heat run up from below and flatten under the boots. */
    private static void lavaHover(CueKit k) {
        draw(k, k.anchor(), 0xFF9628, 0.55, 9, 0.065, -11,-3,-6, -7,3,-3, -4,1,0, 3,1,5);
        draw(k, k.anchor(), 0xFFDF70, 0.5, 7, 0.043, 8,-6,-1, 6,1,3, 2,1,1, -3,1,-3);
        k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 0.8D);
    }

    /** An invisible thread catches the pearl from above and stretches under its weight. */
    static void pearlStasis(CueKit k) {
        if (k.at(0)) {
            draw(k, k.anchor(), 0x72E7C3, 0.66, 12, 0.043, -4,11,-1, 2,8,2, -1,4,0, 0,-3,0, 0,1,0, 0,0,0);
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 1.4D);
        }
        if (k.age() > 0 && k.age() < k.integer("ticks", 60) && k.every(20)) {
            k.point(ChronosArt.sprite(k, ChronosArt.TICK), k.at(0.0D, 0.35D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.lever.click", 0.25D, 1.7D);
        }
    }

    /** The fading path doubles back a short distance beside the shot. */
    private static void seenThisShot(CueKit k) {
        draw(k, k.anchor(), INK, 0.5, 8, 0.035, 1,0,5, 2,1,-4, 1,0,-9, 0,0,-4, 0,0,-2);
        k.sound("minecraft:block.note_block.hat", 0.4D, 0.6D);
    }

    /** Shattered Stillness: the stasis dome breaks into glass that falls from its shell. */
    private static void shatteredStillness(CueKit k) {
        double radius = k.number("radius", 3.0D);
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.8D, 0.8D);
        }
        if (k.at(1)) {
            CueKit.Brush glass = k.block(Id.minecraft("glass"));
            int shards = k.count(16);
            for (int shard = 0; shard < shards; shard++) {
                double height = k.random().nextDouble();
                double across = Math.sqrt(Math.max(0.0D, 1.0D - height * height));
                Vec3 spoke = ChronosArt.spoke(k.random().nextDouble() * 360.0D);
                k.point(glass, center.add(spoke.multiply(across * radius)).add(0.0D, height * radius, 0.0D),
                        spoke.multiply(0.04D).add(0.0D, -0.05D, 0.0D));
            }
            k.sound("minecraft:block.amethyst_cluster.break", 0.6D, 0.6D);
        }
    }

    /** A crooked root grabs the risen mob at the ankle. */
    private static void stalledGraves(CueKit k) {
        Vec3 ground = k.at(0.0D, -0.9D, 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("adapt:dirt_clod"), ground, Vec3.UP, 35.0D, 8, 0.12D, 0.24D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            draw(k, ground, 0x986F53, 0.63, 9, 0.073, 8,0,4, 5,4,3, 4,2,5, -1,3,6, -4,8,3);
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 0.8D);
        }
    }

    /** A pair of whitecaps lift and stop just short of breaking. */
    private static void stoppedTide(CueKit k) {
        double radius = k.number("radius", 2.9D);
        draw(k, k.anchor(), TIDE, radius, 16, 0.085, -9,0,-2, -6,1,1, -5,3,2, -3,3,3, -3,3,3, -3,3,3);
        draw(k, k.anchor(), 0xCAFAFF, radius, 13, 0.05, 3,0,5, 6,2,3, 8,1,0, 9,2,-1, 9,2,-1);
        k.sound("minecraft:block.bubble_column.bubble_pop", 0.6D, 0.6D);
        k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 0.7D);
    }

    /** A line of stored height crumples against the landing point. */
    private static void suspendedSmash(CueKit k) {
        draw(k, k.anchor(), HONEY, 0.9, 7, 0.095, 0,16,0, 1,6,2, 0,1,2, 6,2,4, 8,1,5);
        k.sound("minecraft:entity.generic.big_fall", 0.5D, 0.8D);
        k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.6D);
    }
}
