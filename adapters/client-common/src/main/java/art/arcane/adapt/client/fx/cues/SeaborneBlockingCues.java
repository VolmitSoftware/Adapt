package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Blocking: Trident Guard's loaded throw, Spray Shield's soak and Lightning Rod's answer bolt. */
final class SeaborneBlockingCues {
    static final int GUARD_TICKS = 10;
    static final int SPRAY_TICKS = 10;
    static final int ROD_TICKS = 10;
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final int FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final int RING_SLOT = 0;
    private static final int PIP_SLOT = 4;
    private static final int TRAIL_SLOT = 8;
    private static final int BOLT_SLOT = 12;
    private static final int FLOOR_SLOT = BOLT_SLOT + ElementLooks.BOLT_SLOTS;
    /** Blocks the loaded throw's cord reaches back behind the trident. */
    private static final double STREAK = 1.4D;

    private SeaborneBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.timed("trident_guard", GUARD_TICKS, SeaborneBlockingCues::tridentGuard);
        cues.timed("spray_shield", SPRAY_TICKS, SeaborneBlockingCues::sprayShield);
        cues.timed("lightning_rod", ROD_TICKS, SeaborneBlockingCues::lightningRod);
    }

    /**
     * Trident Guard. A charge loading sends a water ring running up the trident from the hand, with one glass pip per
     * charge held; a loaded throw trails a water cord that sparks; the hit opens a glass ring at the creature's feet
     * under the bolt.
     */
    static void tridentGuard(CueKit k) {
        int charges = Math.max(1, k.integer("charges", 1));
        if (k.flag("load")) {
            int cap = Math.max(charges, k.integer("cap", charges));
            Vec3 direction = k.vector("direction", k.look());
            Vec3 along = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : k.look();
            Vec3 hand = k.anchor();
            double run = Shells.ease((k.age() + 1.0D) / 6.0D);
            double fade = k.envelope(1, 5) * k.firstPersonFade(hand);
            ElementLooks.ring(k, RING_SLOT, hand.add(along.multiply(0.2D + 0.9D * run)), along, 0.14D, 0.05D, fade, WATER);
            for (int pip = 0; pip < Math.min(cap, PIP_SLOT); pip++) {
                double lit = pip < charges ? 1.0D : 0.25D;
                ElementLooks.ring(k, PIP_SLOT + pip, hand.add(along.multiply(0.3D * (pip + 1))), along, 0.06D, 0.03D,
                        fade * lit, GLASS);
            }
            if (k.at(0)) {
                k.sound("minecraft:item.trident.return", 0.35D, 1.1D + 0.15D * charges);
            }
            return;
        }
        if (k.flag("trail")) {
            Vec3 moving = k.motion();
            Vec3 along = moving.lengthSquared() > 1.0E-4D ? moving.normalize() : k.heading();
            Vec3 tip = k.anchor();
            Looks.tether(k, TRAIL_SLOT, tip.subtract(along.multiply(STREAK)), tip, 0.03D + 0.01D * charges,
                    k.envelope(1, 3) * k.firstPersonFade(tip), WATER);
            if (k.every(2)) {
                k.point(k.brush("adapt:shock_arc", "minecraft:electric_spark"), tip.subtract(along.multiply(0.5D)), Vec3.ZERO);
            }
            return;
        }
        if (!k.flag("hit")) {
            return;
        }
        double height = k.number("height", 1.8D);
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Vec3 chest = k.at(0.0D, height * 0.6D, 0.0D);
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        ElementLooks.ring(k, FLOOR_SLOT, floor, Vec3.UP, 0.3D + 0.3D * charges * run, 0.1D, k.envelope(1, 5), GLASS);
        if (k.flag("bolt")) {
            ElementLooks.bolt(k, BOLT_SLOT, chest.add(0.0D, 2.5D, 0.0D), chest, 0.04D, ElementLooks.strike(k, 2), WATER);
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), chest, k.count(4 + charges * 2), 0.3D, 0.08D);
        }
    }

    /**
     * Spray Shield. On a block a fan of foam sprays off the shield face with a glass rim flash; while the soak lasts
     * drops fall from the body now and then.
     */
    static void sprayShield(CueKit k) {
        if (k.flag("soak")) {
            Vec3 body = k.at(0.0D, 1.0D, 0.0D);
            if (k.every(4) && k.firstPersonFade(body) > 0.1D) {
                Vec3 drop = body.add(k.gauss(0.25D), k.gauss(0.3D), k.gauss(0.25D));
                k.point(k.brush("adapt:tide_glint", "minecraft:dripping_water"), drop, new Vec3(0.0D, -0.04D, 0.0D));
            }
            return;
        }
        if (!k.flag("spray")) {
            return;
        }
        Vec3 direction = k.vector("direction", k.look());
        Vec3 face = k.anchor();
        double fade = k.firstPersonFade(face);
        SeaFoam.PROW.draw(k, RING_SLOT, face, direction, k.progress(), FOAM);
        ElementLooks.ring(k, PIP_SLOT, face, direction, 0.3D, 0.04D, k.envelope(1, 5) * fade, GLASS);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:splash"), face, direction, 50.0D, k.count(6), 0.1D, 0.25D);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.5D);
        }
    }

    /**
     * Lightning Rod. A water bolt cracks from the shield to whoever dealt the blocked hit, and a ring opens at their
     * feet; a blocked shot's bolt is thinner and longer.
     */
    static void lightningRod(CueKit k) {
        double height = k.number("height", 1.8D);
        Vec3 chest = k.at(0.0D, height * 0.6D, 0.0D);
        Vec3 from = k.vector("from", chest.add(0.0D, 0.0D, -1.5D));
        double width = k.flag("shot") ? 0.03D : 0.05D;
        ElementLooks.bolt(k, BOLT_SLOT, from, chest, width, ElementLooks.strike(k, 2) * k.firstPersonFade(from), WATER);
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        ElementLooks.ring(k, FLOOR_SLOT, k.ground().add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.3D + 0.6D * run, 0.12D,
                k.envelope(1, 5), GLASS);
        if (k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), chest, k.count(6), 0.3D, 0.08D);
            k.sound("minecraft:item.trident.thunder", 0.4D, 1.4D);
        }
    }
}
