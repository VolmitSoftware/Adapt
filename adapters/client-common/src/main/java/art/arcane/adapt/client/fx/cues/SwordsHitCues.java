package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Swords's secondary cues: hit pulses, bleed pulses, cyclone nicks, the gap-closer, grinds and challenge marks. */
final class SwordsHitCues {
    private static final Rgb STEEL = Rgb.of(0xDFE6EE);
    private static final Rgb GOLD = Rgb.of(0xFFC94A);

    private SwordsHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hit_pulse", 2, SwordsHitCues::hitPulse);
        cues.cue("bleed_pulse", 30, SwordsHitCues::bleedPulse);
        cues.cue("cyclone_nick", 1, SwordsHitCues::cycloneNick);
        cues.cue("verdict_lunge", 3, SwordsHitCues::verdictLunge);
        cues.cue("grind_set", 8, SwordsHitCues::grindSet);
        cues.cue("challenge", 1, SwordsHitCues::challenge);
    }

    /**
     * A thin steel nick drawn across the struck body along the swing, then a few glints peel off it: one line for a
     * plain hit, a second crossing line for a crit, and an impact ring behind a heavy one.
     */
    private static void hitPulse(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        int weight = k.integer("weight", 0);
        CueKit.Brush nick = k.brush("adapt:swords/glint", "minecraft:crit").tint(STEEL);
        Vec3 nickStart = k.anchor().add(side.multiply(0.4D)).add(0, 0.25D, 0);
        Vec3 cut = side.multiply(-0.8D).add(0, -0.45D, 0);
        double t = k.age() == 0 ? 0.48D : 1D;
        k.mesh(0, WorldMeshes.lathe(GearMeshes.STRAND, nickStart, new double[]{0, 0.032D, 0},
                new double[]{cut.length() * t, cut.length() * (t - 0.24D), 0}).axis(cut).segments(5)
                .tint(weight >= 2 ? GOLD.packed() : STEEL.packed()).alpha(0.9D));
        if (k.at(0)) {
            Vec3 from = k.anchor().add(side.multiply(0.4D)).add(0.0D, 0.25D, 0.0D);
            Vec3 to = k.anchor().subtract(side.multiply(0.4D)).add(0.0D, -0.2D, 0.0D);
            k.line(nick, from, to, 5, Vec3.ZERO);
            if (weight >= 1) {
                k.line(nick, from.add(0.0D, -0.45D, 0.0D), to.add(0.0D, 0.45D, 0.0D), 5, Vec3.ZERO);
            }
            k.sound("minecraft:entity.experience_orb.pickup", 0.2D, 1.4D);
        }
        if (weight >= 2 && k.at(1)) {
            k.point(nick, nickStart.add(cut), cut.multiply(0.15D));
            k.sound("minecraft:entity.player.attack.strong", 0.35D, 0.9D);
        }
    }

    /** Two or three drops well out of the wound in turn and run down the body, thinning as they go. */
    /** One bleed beat: a drop runs off the wound and leaves a small stain at the feet that soaks away. */
    private static void bleedPulse(CueKit k) {
        Vec3 ground = k.at(0.0D, -0.78D, 0.0D);
        double turn = GearMeshes.lay(ground.add(k.number("seed", 0.0D), 0.0D, 0.0D));
        Vec3 spot = ground.add(Math.cos(turn) * 0.3D, 0.0D, Math.sin(turn) * 0.3D);
        GearMeshes.splat(k, 0, 0xA01818, spot, 0.22D, turn, 2, 28);
        if (k.at(0)) {
            k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.at(0.0D, 0.2D, 0.0D), new Vec3(0.0D, -0.08D, 0.0D));
        }
    }

    /** The cyclone grazes a body: a short crimson arc on its flank, curving with the spin, and a spatter flung outward. */
    private static void cycloneNick(CueKit k) {
    }

    /** Speedlines stream back past the lunging blade and a closing crescent forms ahead of it. */
    private static void verdictLunge(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(2)) {
            k.arc(k.brush("adapt:swords/crescent", "minecraft:sweep_attack").tint(GOLD), k.anchor().add(heading.multiply(1.2D)), heading,
                    0.9D, 80.0D, 5, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.4D);
        }
    }

    /** The stone rasps along the off-hand blade: a run of sparks travels hilt to tip, then the edge glints once. */
    private static void grindSet(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        Vec3 hilt = k.anchor().subtract(side.multiply(0.35D)).add(heading.multiply(0.2D));
        Vec3 tip = hilt.add(heading.multiply(0.9D)).add(0.0D, 0.25D, 0.0D);
        if (k.during(0, 7)) {
            double t = k.age() / 7.0D;
            Vec3 contact = hilt.add(tip.subtract(hilt).multiply(t));
            k.cone(k.brush("adapt:forge_spark", "minecraft:crit"), contact, side.multiply(-1.0D).add(0.0D, 0.35D, 0.0D), 25.0D, 2, 0.12D, 0.25D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grindstone.use", 0.8D, 1.3D);
            k.sound("minecraft:item.axe.strip", 0.5D, 1.5D);
        }
    }

    /**
     * A challenge met: a ring of blades stands up round the player point-down, rises and folds into a single glint over
     * the head. {@code variant} tints it for the skill moment (0 flow, 1 cyclone, 2 execute, 3 riposte).
     */
    private static void challenge(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:ui.toast.challenge_complete", 0.6D, 1.0D);
        }
    }
}
