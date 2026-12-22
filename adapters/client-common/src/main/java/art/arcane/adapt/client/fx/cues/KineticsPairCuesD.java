package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Axes mutation: Hurled Maul, Hew and Hammer and Cleaving Lance. */
final class KineticsPairCuesD {
    static final int MAUL_TICKS = 10;
    static final int HEW_TICKS = 8;
    static final int CLEAVE_TICKS = 8;
    private static final Id STONE = Id.minecraft("stone");

    private KineticsPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("hurled_maul", MAUL_TICKS, KineticsPairCuesD::hurledMaul);
        cues.cue("hew_and_hammer", HEW_TICKS, KineticsPairCuesD::hewAndHammer);
        cues.cue("cleaving_lance", CLEAVE_TICKS, KineticsPairCuesD::cleavingLance);
    }

    /**
     * Hurled Maul. Phase 0 at the hand: a short white recoil streak behind the throw with a low whistle while the mace
     * itself flies as a display. Phase 1 where it lands: an orange crack and a pressure ring run out to the smash
     * radius and the ground block's crumbs ring the crater. Phase 2 at the thrower: a pale streak from the crater side
     * as the mace comes home with a breeze whoosh.
     */
    static void hurledMaul(CueKit k) {
        Vec3 given = k.vector("direction", k.heading());
        Vec3 along = given.lengthSquared() > 1.0E-6D ? given.normalize() : k.heading();
        int phase = k.integer("phase", 0);
        if (phase == 0) {
            MotionArt.thrust(k, 0, k.anchor().subtract(along.multiply(0.8D)), k.anchor(), 0.05D, 0, 5,
                    SkillMaterial.KINETICS_AIR.packed());
            if (k.at(0)) {
                k.sound("minecraft:item.trident.throw", 0.8D, 0.6D);
            }
            return;
        }
        if (phase == 2) {
            MotionArt.thrust(k, 0, k.anchor().add(along.multiply(1.2D)), k.anchor(), 0.04D, 0, 5,
                    SkillMaterial.KINETICS_AIR.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.breeze.whirl", 0.6D, 1.2D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        CueKit.Brush ground = k.block(k.id("block", STONE));
        MotionArt.crack(k, 0, k.anchor(), radius * 0.6D, 0, 9, SkillMaterial.KINETICS_IMPACT.packed());
        Looks.wave(k, 1, k.at(0.0D, 0.05D, 0.0D), 0.3D, radius, 0, 6, 4, SkillMaterial.KINETICS_AIR.packed());
        if (k.at(0)) {
            for (int i = 0; i < 12; i++) {
                Vec3 spoke = CueKit.turn(new Vec3(radius, 0.0D, 0.0D), i * 30.0D);
                k.scatter(ground, k.anchor().add(spoke).add(0.0D, 0.1D, 0.0D), 2, 0.15D, 0.08D);
            }
            k.sound("minecraft:item.mace.smash_ground_heavy", 1.0D, 0.9D);
        }
    }

    /**
     * Hew and Hammer. Phase 0 at the creature's side: bark chips fly off the axe bite. Phase 1 at its feet: the forced
     * smash lands as a bark-coloured ring and an orange crack, with the ground's crumbs kicked up, and steel chips fly
     * when the axe had knocked a shield down.
     */
    static void hewAndHammer(CueKit k) {
        if (k.integer("phase", 0) == 0) {
            if (k.at(0)) {
                Vec3 given = k.vector("direction", k.heading());
                Vec3 back = given.lengthSquared() > 1.0E-6D ? given.normalize().multiply(-1.0D) : Vec3.UP;
                k.cone(k.brush("rock_chip").tint(SkillMaterial.AXES_BARK), k.anchor(), back.add(0.0D, 0.4D, 0.0D), 45.0D,
                        6, 0.1D, 0.25D);
                k.sound("minecraft:block.wood.hit", 0.5D, 0.9D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 1.2D));
        MotionArt.crack(k, 0, k.anchor(), radius, 0, 8, SkillMaterial.KINETICS_IMPACT.packed());
        Looks.wave(k, 1, k.at(0.0D, 0.05D, 0.0D), 0.2D, radius + 0.8D, 0, 5, 3, SkillMaterial.AXES_BARK.packed());
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", STONE)), k.at(0.0D, 0.1D, 0.0D), 10, radius * 0.5D, 0.1D);
            if (k.flag("shield")) {
                k.cone(k.brush("rock_chip").tint(SkillMaterial.AXES_STEEL), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 60.0D, 6, 0.1D, 0.3D);
            }
            k.sound("minecraft:item.mace.smash_ground_heavy", 0.9D, 1.0D);
        }
    }

    /**
     * Cleaving Lance. Phase 0 at the runner: a pale crescent sweeps the cone in front at waist height. Phase 1 at each
     * foe the cone struck: steel chips knocked off its armor, away from the lance.
     */
    static void cleavingLance(CueKit k) {
        Vec3 given = k.vector("direction", k.heading());
        Vec3 along = given.lengthSquared() > 1.0E-6D ? given.normalize() : k.heading();
        if (k.integer("phase", 0) == 1) {
            if (k.at(0)) {
                k.cone(k.brush("rock_chip").tint(SkillMaterial.AXES_STEEL), k.anchor(), along.add(0.0D, 0.3D, 0.0D), 40.0D,
                        5, 0.1D, 0.25D);
            }
            return;
        }
        double depth = Math.max(1.0D, k.number("depth", 3.0D));
        double degrees = Math.max(10.0D, k.number("degrees", 90.0D));
        MotionArt.sweep(k, 0, k.at(0.0D, 1.0D, 0.0D), CueKit.flat(along), depth, degrees, 0, CLEAVE_TICKS,
                SkillMaterial.KINETICS_AIR.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.8D);
        }
    }
}
