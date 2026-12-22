package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth leading Hunter: smoke carries the action, Hunter's blood carries the result. Stalker's Ramp's red ring on the
 * target and the blood trail drawn in from the last one, Borrowed Bruises' tether from the struck decoy to you, and
 * Wounded Prey's beads of blood off a panicking creature.
 */
final class StealthHunterCues {
    static final int RAMP_TICKS = 12;
    static final int TETHER_TICKS = 10;
    static final int PANIC_TICKS = 60;
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final double RAMP_RADIUS = 0.6D;
    private static final double TRAIL_GROW_TICKS = 6.0D;
    private static final int BEAD_PERIOD = 8;

    private StealthHunterCues() {
    }

    static void register(CueSet cues) {
        cues.cue("stalkers_ramp", RAMP_TICKS, StealthHunterCues::stalkersRamp);
        cues.cue("borrowed_bruises", TETHER_TICKS, StealthHunterCues::borrowedBruises);
        cues.timed("wounded_prey", PANIC_TICKS, StealthHunterCues::woundedPrey);
    }

    /**
     * Stalker's Ramp: a ring of blood with a smoke edge, fuller the higher the ramp, flares round the target and, when the ramp came from another
     * target, a thin trail of blood draws in from where that one stood.
     */
    static void stalkersRamp(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        double fill = Math.min(1.0D, k.number("stacks", 1.0D) / Math.max(1.0D, k.number("cap", 1.0D)));
        double alpha = (0.45D + 0.4D * fill) * k.envelope(3, 5);
        double spin = age * 40.0D;
        StealthArt.curl(k, 0, at, RAMP_RADIUS * (0.85D + 0.15D * fill), spin, 300.0D, 0.12D, BLOOD, alpha);
        StealthArt.curl(k, 1, at, RAMP_RADIUS * 1.12D, spin + 25.0D, 260.0D, 0.06D, StealthArt.SMOKE_DARK, 0.5D * alpha);
        Vec3 from = k.vector("from", null);
        if (from != null) {
            Vec3 along = at.subtract(from);
            double reach = Math.sqrt(along.lengthSquared()) * Shells.ease(Math.min(1.0D, (age + 1.0D) / TRAIL_GROW_TICKS));
            StealthArt.tongue(k, 2, from, along, reach, 0.35D, 0.07D, BLOOD, 0.8D * k.envelope(2, 6));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.attack.crit"), at, 0.5D, 0.8D);
        }
    }

    /** Borrowed Bruises: a thin red tether pulses from the struck decoy to you and smoke curls off the decoy. */
    static void borrowedBruises(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 to = k.vector("to", at.add(0.0D, 0.0D, 2.0D));
        int age = k.age();
        double pulse = 0.6D + 0.4D * Math.sin(age * 1.2D);
        Vec3 along = to.subtract(at);
        StealthArt.tongue(k, 0, at, along, Math.sqrt(along.lengthSquared()), 0.25D, 0.05D + 0.03D * pulse, BLOOD,
            0.85D * k.envelope(2, 5));
        StealthArt.curl(k, 1, at, 0.4D, age * 50.0D, 240.0D, 0.1D, StealthArt.SMOKE_DARK, 0.5D * k.envelope(3, 5));
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.hurt"), at, 0.3D, 0.7D);
        }
    }

    /** Wounded Prey: beads of blood form at the creature's flank and fall to the ground as it runs. */
    static void woundedPrey(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        Vec3 floor = k.groundAt(at);
        double floorY = floor == null ? at.y() - 0.1D : floor.y();
        int phase = age % BEAD_PERIOD;
        for (int bead = 0; bead < 2; bead++) {
            Vec3 from = at.add(Math.cos(age * 0.3D + bead * 3.1D) * 0.25D, 0.7D + 0.2D * bead, Math.sin(age * 0.3D + bead * 3.1D) * 0.25D);
            StealthArt.drip(k, bead, BLOOD, from, 0.04D, 0.18D, age - phase - bead * 3, floorY, 6, 0.85D * k.envelope(2, 6));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.wolf.whine"), at, 0.8D, 1.6D);
        }
    }
}
