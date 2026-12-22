package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Agility: Storm Dash's strikes and streak, Javelin Run's throw and Sky Current's air jets. */
final class SeabornePairCues {
    static final int STRIKE_TICKS = 8;
    static final int TRAIL_TICKS = 8;
    static final int JAVELIN_TICKS = 80;
    static final int JET_TICKS = 6;
    /** Blocks the streaks reach back behind what they follow. */
    private static final double STREAK = 1.6D;

    private SeabornePairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("storm_dash", STRIKE_TICKS, SeabornePairCues::stormDash);
        cues.timed("storm_dash_trail", TRAIL_TICKS, SeabornePairCues::stormDashTrail);
        cues.timed("javelin_run", JAVELIN_TICKS, SeabornePairCues::javelinRun);
        cues.timed("sky_current", JET_TICKS, SeabornePairCues::skyCurrent);
    }

    /** The way {@code k}'s anchor is travelling, flat when it stands still. */
    private static Vec3 travel(CueKit k, Vec3 fallback) {
        Vec3 moving = k.motion();
        if (moving.lengthSquared() > 1.0E-4D) {
            return moving.normalize();
        }
        return fallback.lengthSquared() > 1.0E-6D ? fallback.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    /**
     * Storm Dash strike. A cyan bolt cracks from the dasher's body to the creature, and a ring of pale air kicks out at
     * the creature's feet with a puff of dust.
     */
    static void stormDash(CueKit k) {
        double height = k.number("height", 1.8D);
        Vec3 chest = k.at(0.0D, height * 0.6D, 0.0D);
        Vec3 from = k.vector("from", chest.add(0.0D, 0.0D, -1.5D));
        double strike = ElementLooks.strike(k, 2);
        ElementLooks.bolt(k, 0, from, chest, 0.045D, strike * k.firstPersonFade(from), SkillMaterial.SEABORNE_WATER.packed());
        Vec3 floor = k.ground();
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        ElementLooks.ring(k, ElementLooks.BOLT_SLOTS, floor.add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.3D + 0.6D * run, 0.12D,
                k.envelope(1, 5), SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), chest, k.count(5), 0.3D, 0.08D);
            k.scatter(k.brush("minecraft:poof"), floor.add(0.0D, 0.1D, 0.0D), k.count(3), 0.3D, 0.03D);
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.4D);
        }
    }

    /** Storm Dash streak. A thin cyan cord trails the dasher's body for the watched ticks, sparking now and then. */
    static void stormDashTrail(CueKit k) {
        Vec3 along = travel(k, k.heading());
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        double strength = k.envelope(2, 4) * k.firstPersonFade(body);
        Looks.tether(k, 0, body.subtract(along.multiply(STREAK)), body, 0.05D, strength, SkillMaterial.SEABORNE_WATER.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.4D);
        }
        if (k.every(3) && strength > 0.1D) {
            k.point(k.brush("adapt:shock_arc", "minecraft:electric_spark"), body.subtract(along.multiply(0.6D)), Vec3.ZERO);
        }
    }

    /**
     * Javelin Run. In flight a pale wind cord trails the trident; on a hit a cyan splash ring opens at the contact
     * point with a few drops thrown out.
     */
    static void javelinRun(CueKit k) {
        if (k.flag("hit")) {
            Vec3 at = k.anchor();
            Vec3 axis = k.vector("direction", Vec3.ZERO);
            Vec3 normal = axis.lengthSquared() > 1.0E-6D ? axis.normalize() : Vec3.UP;
            double run = Shells.ease((k.age() + 1.0D) / 5.0D);
            ElementLooks.ring(k, 0, at, normal, 0.2D + 0.5D * run, 0.1D, k.envelope(1, 5), SkillMaterial.SEABORNE_WATER.packed());
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:splash"), at, k.count(6), 0.25D, 0.15D);
                k.sound("minecraft:item.trident.hit", 0.6D, 1.5D);
            }
            return;
        }
        Vec3 along = travel(k, k.heading());
        Vec3 tip = k.anchor();
        double strength = k.envelope(1, 3) * k.firstPersonFade(tip);
        Looks.tether(k, 0, tip.subtract(along.multiply(STREAK * 1.5D)), tip, 0.04D, strength * 0.8D,
                SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.5D);
        }
    }

    /**
     * Sky Current. A ring of foam spray opens across the jet's line at the body, with a short water cord trailing
     * behind; a breach throws a splash up from the surface first.
     */
    static void skyCurrent(CueKit k) {
        Vec3 heading = k.vector("direction", k.heading());
        Vec3 along = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : Vec3.UP;
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        double fade = k.firstPersonFade(body);
        double run = Shells.ease((k.age() + 1.0D) / 4.0D);
        ElementLooks.ring(k, 0, body.subtract(along.multiply(0.4D + 0.4D * run)), along, 0.35D + 0.4D * run, 0.12D,
                k.envelope(1, 4) * fade, SkillMaterial.SEABORNE_FOAM.packed());
        Vec3 trailing = travel(k, along);
        Looks.tether(k, 2, body.subtract(trailing.multiply(STREAK)), body, 0.06D, k.envelope(1, 3) * fade,
                SkillMaterial.SEABORNE_WATER.packed());
        if (k.flag("breach") && k.age() < 5) {
            ElementLooks.splash(k, 3, k.at(0.0D, -0.5D, 0.0D), 0.4D + 0.1D * k.age(), 1.0D - 0.2D * k.age(), 1.0D - k.age() / 5.0D);
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:bubble_pop"), body, k.count(4), 0.3D, 0.03D);
            k.sound(k.flag("breach") ? "minecraft:entity.dolphin.splash" : "minecraft:entity.player.splash", 0.6D,
                    k.flag("breach") ? 1.1D : 1.4D);
        }
        if (k.every(2)) {
            k.point(k.brush("minecraft:splash"), body.subtract(trailing.multiply(0.8D)), Vec3.ZERO);
        }
    }
}
