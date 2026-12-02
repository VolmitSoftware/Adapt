package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos pair cues that stop something in place: held shots, pinned mobs, frozen water and the fields around them. */
final class ChronosPairHoldCues {
    private static final Rgb BLOOD = Rgb.of(0x8A0F14);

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

    /** Arrow Stop: a ring sets round the caught shots at the bubble's radius. */
    private static void arrowStop(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), k.number("radius", 0.4D), 10, 0.0D, 0.0D);
        k.sound("minecraft:block.amethyst_block.resonate", 0.45D, 1.6D);
    }

    /** Frozen Prey: the pinned mob throws a ring of afterimages; its dimmed eyes show the hold. */
    private static void frozenPrey(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.GHOST), k.anchor(), 0.5D, 8, 0.1D, 0.0D);
        k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.4D);
    }

    /** Hanging Draw: a ring opens at the bow as the held shot leaves. */
    private static void hangingDraw(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), 0.4D, 8, 0.05D, 0.0D);
        k.sound("minecraft:entity.arrow.shoot", 0.4D, 1.6D);
    }

    /** Held Bleed on its anchor beside the mob: one frozen droplet per stored pulse, hanging still in a ring. */
    private static void heldBleed(CueKit k) {
        if (!k.every(10)) {
            return;
        }
        Vec3 center = k.anchor();
        int drops = Math.max(1, Math.min(16, k.integer("count", 1)));
        double radius = k.number("radius", 0.4D);
        CueKit.Brush mote = k.brush("adapt:blood_mote");
        for (int drop = 0; drop < drops; drop++) {
            k.point(mote, center.add(ChronosArt.spoke(360.0D * drop / drops).multiply(radius)), Vec3.ZERO);
        }
    }

    /** Held Bleed's release: the stored blood bursts from the mob with the damage. */
    private static void heldBleedRelease(CueKit k) {
        int drops = Math.max(4, Math.min(12, k.integer("count", 1)));
        k.scatter(k.dust(BLOOD, 0.9F), k.anchor(), drops, 0.35D, 0.06D);
        k.sound("minecraft:block.amethyst_block.break", 0.5D, 0.6D);
    }

    /** Held Combo: a tick; the HUD counts the hold down. */
    private static void heldCombo(CueKit k) {
        k.sound("minecraft:block.note_block.hat", 0.45D, 0.8D);
    }

    /** Held Fireballs: a ring closes on the fireball as it stops. */
    private static void heldFireballs(CueKit k) {
        if (k.at(0)) {
            k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), 0.8D, 10, -0.08D, 0.0D);
            k.sound("minecraft:block.glass.place", 0.5D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
        }
    }

    /** Lava Hover: one ring under the feet as the hold starts; the HUD hourglass drains it. */
    private static void lavaHover(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.at(0.0D, 0.02D, 0.0D), 0.6D, 10, 0.0D, 0.0D);
        k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 0.8D);
    }

    /** Pearl Stasis: a ring closes on the pearl as it stops, then one clock tick beside it each second it hangs. */
    private static void pearlStasis(CueKit k) {
        if (k.at(0)) {
            ChronosArt.closing(k, k.anchor(), 0.6D, 10, 0.06D);
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 1.4D);
        }
        if (k.age() > 0 && k.age() < k.integer("ticks", 60) && k.every(20)) {
            k.point(ChronosArt.sprite(k, ChronosArt.TICK), k.at(0.0D, 0.35D, 0.0D), Vec3.ZERO);
        }
    }

    /** Seen This Shot: a small ring sets round the shot as it slows. */
    private static void seenThisShot(CueKit k) {
        k.ring(ChronosArt.sprite(k, ChronosArt.RING), k.anchor(), 0.3D, 8, 0.0D, 0.0D);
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

    /** Stalled Graves: the mob claws up in a spray of dirt and a ring locks it in place. */
    private static void stalledGraves(CueKit k) {
        Vec3 ground = k.at(0.0D, -0.9D, 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("adapt:dirt_clod"), ground, Vec3.UP, 35.0D, 8, 0.12D, 0.24D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.8D);
        }
        if (k.at(3)) {
            k.ring(ChronosArt.sprite(k, ChronosArt.RING), ground, 0.6D, 10, 0.0D, 0.0D);
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 0.8D);
        }
    }

    /** Stopped Tide: one glinting ring marks the edge of the stilled water. */
    private static void stoppedTide(CueKit k) {
        double radius = k.number("radius", 2.9D);
        k.ring(k.brush("adapt:tide_glint"), k.at(0.0D, 0.05D, 0.0D), radius, Math.max(10, Math.min(24, (int) Math.round(radius * 6.0D))),
                0.0D, 0.0D);
        k.sound("minecraft:block.bubble_column.bubble_pop", 0.6D, 0.6D);
        k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 0.7D);
    }

    /** Suspended Smash: the kept height lands; the ground shock shows the area. */
    private static void suspendedSmash(CueKit k) {
        k.sound("minecraft:entity.generic.big_fall", 0.5D, 0.8D);
        k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.6D);
    }
}
