package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul and Chronos pair cues drawn as geometry: Reckoning and Killing Jar. */
final class TragOulChronosPairCues {
    private static final Vec3 CHIP = new Vec3(0.06D, 0.06D, 0.06D);
    private static final int WHITE = 0xFFFFFF;
    private static final double SWEEP_RADIUS = 1.1D;
    private static final int SWEEP_TICKS = 8;
    private static final int STREAK_DELAY = 4;
    private static final int MOTE_TICKS = 16;
    private static final double MOTE_REACH = 2.5D;

    private TragOulChronosPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("reckoning", 18, TragOulChronosPairCues::reckoning);
        cues.cue("killing_jar", 18, TragOulChronosPairCues::killingJar);
    }

    // Reckoning: a white clock hand sweeps once round the player inside a brass ring, then a red streak runs from the
    // player to each attacker that pays and chips of blood burst where it lands.
    static void reckoning(CueKit k) {
        int phase = k.integer("phase", 0);
        if (phase == 0) {
            sweep(k);
        } else if (phase == 1) {
            streak(k);
        } else {
            payoff(k);
        }
    }

    private static void sweep(CueKit k) {
        Vec3 center = k.anchor();
        double turn = TragOulArt.clamp((k.age() + 1.0D) / SWEEP_TICKS);
        double angle = turn * Math.PI * 2.0D;
        Vec3 tip = center.add(Math.cos(angle) * SWEEP_RADIUS, 0.0D, Math.sin(angle) * SWEEP_RADIUS);
        double fade = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * TragOulArt.fade(k.age(), SWEEP_TICKS, SWEEP_TICKS + 6)
                * k.firstPersonFade(center);
        TragOulArt.link(k, 0, center, tip, 1.0D, 0.0D, 0.0D, 0.04D, WHITE, 0.9D * fade);
        ElementLooks.ring(k, 1, center, Vec3.UP, SWEEP_RADIUS, 0.08D, 0.7D * fade, SkillMaterial.CHRONOS_BRASS.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.7D, 1.6D);
        }
    }

    private static void streak(CueKit k) {
        Vec3 chest = k.anchor();
        Vec3 attacker = chest.add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        double age = k.age() - STREAK_DELAY;
        double head = Shells.ease(TragOulArt.clamp((age + 1.0D) / 4.0D));
        double tail = TragOulArt.clamp((age - 4.0D) / 4.0D);
        TragOulArt.link(k, 0, chest, attacker, head, tail, 0.12D, 0.05D, TragOulArt.BLOOD, 0.9D * k.firstPersonFade(chest));
    }

    private static void payoff(CueKit k) {
        int start = STREAK_DELAY + 4;
        TragOulArt.pieces(k, 0, k.anchor(), null, 5, FxPiece.FRAGMENT, CHIP, TragOulArt.BLOOD, 0.09D, 0.07D, 80.0D, start,
                start + 6, start + 10, 1.0D);
        if (k.at(start)) {
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.6D, 1.0D);
        }
    }

    // Killing Jar: slow red motes lift off a drained mob and drift toward the player. A death in the field sends a red
    // ring across the field's floor out to its edge.
    static void killingJar(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            double radius = Math.max(1.0D, k.number("radius", 8.0D));
            Looks.wave(k, 0, k.ground(), 0.3D, radius, 0, 9, 6, TragOulArt.BLOOD);
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.8D);
            }
            return;
        }
        Vec3 toward = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 heading = TragOulArt.unit(toward, Vec3.UP);
        if (k.during(0, MOTE_TICKS) && k.every(2)) {
            double travel = Math.min(1.0D, k.age() / (double) MOTE_TICKS) * MOTE_REACH;
            Vec3 at = k.anchor().add(heading.multiply(travel)).add(k.gauss(0.12D), 0.04D * k.age() + 0.3D, k.gauss(0.12D));
            k.point(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.9F), at, heading.multiply(0.03D));
        }
        if (k.flag("voice") && k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.4D, 1.2D);
            k.sound("minecraft:entity.generic.drink", 0.25D, 1.2D);
        }
    }
}
