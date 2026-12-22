package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth leading Axes: smoke carries the action, Axes' bark carries the result. Ambush Cleave's bark arc and chips on
 * each creature the cone reaches, Woodsman's Switch's full turn of bark and smoke, Headsman's Hew's heavy chop.
 */
final class StealthAxesCues {
    static final int CLEAVE_TICKS = 8;
    static final int TURN_TICKS = 10;
    static final int HEW_TICKS = 12;
    private static final int TURN_GROW_TICKS = 5;
    private static final double TURN_RADIUS = 4.0D;

    private StealthAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("ambush_cleave", CLEAVE_TICKS, StealthAxesCues::ambushCleave);
        cues.cue("woodsmans_switch", TURN_TICKS, StealthAxesCues::woodsmansSwitch);
        cues.cue("headsmans_hew", HEW_TICKS, StealthAxesCues::headsmansHew);
    }

    /** Ambush Cleave: a bark arc with a smoke edge wraps the creature the cone reached and sheds a few chips. */
    static void ambushCleave(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        double fade = 1.0D - age / (double) CLEAVE_TICKS;
        double alpha = 0.7D * k.envelope(3, 5);
        StealthArt.curl(k, 0, at, 0.55D, age * 45.0D, 200.0D, 0.14D, AxesArt.BARK, alpha);
        StealthArt.curl(k, 1, at, 0.62D, age * 45.0D + 10.0D, 180.0D, 0.06D, StealthArt.SMOKE_DARK, 0.5D * fade);
        AxesArt.splinters(k, 2, at, null, 3, AxesArt.BARK, 0.05D, 0, 4, CLEAVE_TICKS);
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.attack.sweep"), at, 0.4D, 1.15D);
        }
    }

    /**
     * Woodsman's Switch: a ring of bark with a smoke edge opens round the player to the reach of the turn in five ticks
     * and fades, shedding chips where it starts, under the axe strip.
     */
    static void woodsmansSwitch(CueKit k) {
        Vec3 at = k.anchor().add(0.0D, -0.4D, 0.0D);
        double reach = Math.max(1.0D, k.number("radius", TURN_RADIUS));
        int age = k.age();
        double grown = reach * Shells.ease(Math.min(1.0D, (age + 1.0D) / TURN_GROW_TICKS));
        double alpha = 0.75D * k.envelope(3, 5);
        double spin = age * 70.0D;
        StealthArt.curl(k, 0, at, grown, spin, 360.0D, 0.2D, AxesArt.BARK, alpha);
        StealthArt.curl(k, 1, at, grown * 0.94D, spin + 20.0D, 360.0D, 0.1D, StealthArt.SMOKE_DARK, 0.6D * alpha);
        AxesArt.splinters(k, 2, at.add(0.0D, 0.3D, 0.0D), null, 6, AxesArt.BARK, 0.08D, 0, 6, TURN_TICKS);
        if (k.at(0)) {
            k.sound(Id.minecraft("item.axe.strip"), at, 0.8D, 0.85D);
            k.sound(Id.minecraft("entity.player.attack.sweep"), at, 0.6D, 0.8D);
        }
    }

    /** Headsman's Hew: a heavy chop throws bark chips and a few flakes of armor, with red sparks off the wound. */
    static void headsmansHew(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at.add(0.0D, 0.0D, -2.0D));
        Vec3 away = at.subtract(from).withY(0.0D);
        Vec3 out = away.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : away.normalize();
        AxesArt.splinters(k, 0, at, out, 6, AxesArt.BARK, 0.09D, 0, 7, HEW_TICKS);
        AxesArt.armorFlakes(k, 8, at, null, from, 3);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:damage_indicator"), at, 4, 0.15D, 0.05D);
            k.scatter(k.brush("minecraft:crit"), at, 3, 0.2D, 0.1D);
            k.sound(Id.minecraft("block.wood.break"), at, 0.9D, 0.6D);
            k.sound(Id.minecraft("entity.player.attack.strong"), at, 0.7D, 0.7D);
        }
    }
}
