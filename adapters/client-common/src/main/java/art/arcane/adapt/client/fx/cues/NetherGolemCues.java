package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Golemancy: Hellforge's ember steam and ward flash on a golem, Skull Battery's raised arm and black
 * smoke as a skull leaves, and Furnace Heart's eruption when a golem gets back up.
 */
final class NetherGolemCues {
    static final int HELLFORGE_TICKS = 14;
    static final int BATTERY_TICKS = 12;
    static final int HEART_TICKS = 20;
    private static final double BODY = 1.0D;
    private static final double ARM_RISE = 0.7D;
    private static final double GOLEM_HEIGHT = 2.7D;

    private NetherGolemCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hellforge", HELLFORGE_TICKS, NetherGolemCues::hellforge);
        cues.cue("skull_battery", BATTERY_TICKS, NetherGolemCues::skullBattery);
        cues.cue("furnace_heart", HEART_TICKS, NetherGolemCues::furnaceHeart);
    }

    /**
     * Hellforge. A golem moved to its owner lands in a ring of ember light; one afloat in lava stands in rising steam
     * with a ring of scorch under it; a blast it shrugs off flashes a thin ember shell round its body.
     */
    static void hellforge(CueKit k) {
        Vec3 floor = k.ground();
        double strength = Looks.strength(k, 3.0D, 5.0D) * k.firstPersonFade(floor);
        if (k.flag("ward")) {
            Looks.shell(k, 0, k.at(0.0D, BODY, 0.0D), 1.1D, false, strength, SkillMaterial.NETHER_EMBER.packed());
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, BODY, 0.0D), k.count(6), 0.5D, 0.06D);
                k.sound("minecraft:entity.iron_golem.damage", 0.5D, 0.6D);
            }
            return;
        }
        if (k.flag("lava")) {
            ElementLooks.scorch(k, 0, floor, 0.9D, 0.3D, strength * 0.8D);
            if (k.every(2) && strength > 0.2D) {
                k.point(k.brush("minecraft:cloud"), k.at(k.gauss(0.4D), 0.1D, k.gauss(0.4D)), new Vec3(0.0D, 0.09D, 0.0D));
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.3D), 0.3D, k.gauss(0.3D)),
                        new Vec3(0.0D, 0.05D, 0.0D));
            }
        } else {
            Looks.wave(k, 0, floor, 0.3D, 1.5D, 0, 6, 5, SkillMaterial.NETHER_EMBER.packed());
            if (k.age() < 6 && k.every(2)) {
                k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, 0.2D, 0.0D), k.count(4), 0.5D, 0.05D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 0.5D);
        }
    }

    /**
     * Skull Battery. The golem's arm lifts over its shoulder as the skull leaves and a puff of black smoke follows the
     * skull's first blocks of flight.
     */
    static void skullBattery(CueKit k) {
        Vec3 to = k.vector("to", new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 aim = to.lengthSquared() > 1.0E-6D ? to.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 shoulder = k.anchor().add(0.0D, -0.3D, 0.0D);
        double lift = Looks.strength(k, 3.0D, 5.0D) * k.firstPersonFade(shoulder);
        Looks.tether(k, 0, shoulder, shoulder.add(0.0D, ARM_RISE * Shells.ease((k.age() + 1.0D) / 4.0D), 0.0D), 0.11D, lift,
                SkillMaterial.GOLEMANCY_IRON.packed());
        if (k.age() < 5) {
            Vec3 muzzle = k.anchor().add(aim.multiply(0.25D * k.age()));
            k.point(k.dust(SkillMaterial.NETHER_CRUST, 0.9F), muzzle.add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)),
                    aim.multiply(0.06D));
            k.point(k.brush("minecraft:large_smoke", "minecraft:smoke"), muzzle, aim.multiply(0.04D).add(0.0D, 0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.shoot", 0.5D, 1.4D);
        }
    }

    /**
     * Furnace Heart. Cracks flare orange up the golem's body, a ring of fire runs out to the eruption radius and the
     * ground inside it scorches, with a column of ember and smoke rising off the golem.
     */
    static void furnaceHeart(CueKit k) {
        double radius = Math.max(1.0D, Math.min(8.0D, k.number("radius", 4.0D)));
        Vec3 floor = k.ground();
        double strength = Looks.strength(k, 3.0D, 8.0D) * k.firstPersonFade(floor);
        ElementLooks.flames(k, 0, floor, 0.65D, GOLEM_HEIGHT * 0.7D * strength, strength, false);
        Looks.wave(k, 2, floor, 0.5D, radius, 1, 8, 5, SkillMaterial.NETHER_EMBER.packed());
        ElementLooks.scorch(k, 4, floor, radius * Shells.ease((k.age() + 1.0D) / 6.0D) * 0.8D, 0.35D, strength * 0.7D);
        if (k.age() < 8 && k.every(2)) {
            Vec3 chest = k.at(0.0D, BODY, 0.0D);
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), chest, k.count(6), 0.5D, 0.1D);
            k.point(k.brush("minecraft:large_smoke", "minecraft:smoke"), chest.add(k.gauss(0.3D), 0.8D, k.gauss(0.3D)),
                    new Vec3(0.0D, 0.1D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.damage", 0.8D, 0.7D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.blaze.shoot", 0.8D, 0.8D);
        }
    }
}
