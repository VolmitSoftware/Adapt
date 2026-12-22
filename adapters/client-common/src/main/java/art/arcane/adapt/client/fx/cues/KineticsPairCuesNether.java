package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Nether mutation: Withering Crater, Soulfire Brand and Blast Rider. */
final class KineticsPairCuesNether {
    static final int CRATER_TICKS = 120;
    static final int BRAND_TICKS = 60;
    static final int RIDER_TICKS = 30;
    private static final int ASH = 0x4A4A52;
    private static final int SOOT = 0x2B2B33;
    private static final int CRATER_RING_POINTS = 24;
    private static final double CRATER_SOUL_RING = 0.85D;
    private static final double RIDER_RING = 1.8D;

    private KineticsPairCuesNether() {
    }

    static void register(CueSet cues) {
        cues.cue("blast_rider", RIDER_TICKS, KineticsPairCuesNether::blastRider);
        cues.cue("soulfire_brand", BRAND_TICKS, KineticsPairCuesNether::soulfireBrand);
        cues.cue("withering_crater", CRATER_TICKS, KineticsPairCuesNether::witheringCrater);
    }

    /**
     * Withering Crater. A black-gray smoke ring rolls out from the smash and soul wisps rise from it with the wither
     * skeleton's rattle; a cracked scar holds on the ground for the crater time and a thin ring of soul sparks drifts
     * at its rim every half second until it fades.
     */
    static void witheringCrater(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        int ticks = Math.max(1, Math.min(CRATER_TICKS, k.integer("ticks", 60)));
        Vec3 floor = floorUnder(k);
        MotionArt.crack(k, 0, floor.add(0.0D, -0.07D, 0.0D), Math.min(radius, 2.5D), 0, ticks, SOOT);
        Looks.wave(k, 1, floor.add(0.0D, 0.05D, 0.0D), 0.4D, radius * 2.0D, 0, 6, 3, ASH);
        if (k.at(0)) {
            k.ring(k.brush("minecraft:large_smoke"), floor.add(0.0D, 0.1D, 0.0D), radius * 0.6D, CRATER_RING_POINTS, 0.08D,
                    0.02D);
            k.scatter(k.brush("minecraft:soul"), floor.add(0.0D, 0.3D, 0.0D), 10, radius * 0.5D, 0.03D);
            k.sound("minecraft:entity.wither_skeleton.ambient", 0.8D, 0.7D);
        }
        if (k.age() < ticks && k.age() > 0 && k.every(10)) {
            k.ring(k.brush("minecraft:soul"), floor.add(0.0D, 0.1D, 0.0D), radius * CRATER_SOUL_RING, 6, 0.0D, 0.02D);
        }
    }

    /**
     * Soulfire Brand. Phase 0 on the spear while running: soul flame licks off the tip. Phase 1 on the struck creature:
     * a burst of soul flame with the fire charge, then a coil of soul flame climbs it for the brand time; a creature
     * that fire alone cannot burn shows the coil in soul blue, the rest in ember orange.
     */
    static void soulfireBrand(CueKit k) {
        if (k.integer("phase", 0) == 0) {
            if (k.age() < 2) {
                k.point(k.brush("minecraft:soul_fire_flame"), k.anchor(), new Vec3(k.gauss(0.01D), 0.03D, k.gauss(0.01D)));
                k.point(k.dust(SkillMaterial.NETHER_EMBER, 0.6F), k.anchor(), new Vec3(k.gauss(0.02D), 0.02D, k.gauss(0.02D)));
            }
            return;
        }
        int ticks = Math.max(1, Math.min(BRAND_TICKS, k.integer("ticks", BRAND_TICKS)));
        double height = Math.max(0.6D, k.number("height", 1.8D));
        int tint = k.flag("soul") ? SkillMaterial.NETHER_SOUL.packed() : SkillMaterial.NETHER_EMBER.packed();
        if (k.at(0)) {
            k.cone(k.brush("minecraft:soul_fire_flame"), k.anchor(), k.heading().add(0.0D, 0.3D, 0.0D), 40.0D, 10, 0.05D, 0.2D);
            k.sound("minecraft:item.firecharge.use", 0.7D, 0.8D);
        }
        if (k.age() < ticks) {
            double strength = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (ticks - k.age()) / 5.0D);
            Looks.swirl(k, 0, k.anchor().add(0.0D, -height * 0.5D, 0.0D), 0.42D, height, k.age() * 0.1D, 0.6D * strength, tint);
            if (k.every(4)) {
                k.scatter(k.brush("minecraft:soul_fire_flame"), k.anchor(), 2, 0.3D, 0.02D);
            }
        }
    }

    /**
     * Blast Rider. Phase 0 at the launch: an ember burst at the feet, then ember sparks and soot trail the rider up for
     * a second and a half. Phase 1 at the boosted smash: a fire ring runs out from the target with the blast's thud
     * under the mace hit. Phase 2 on a returned fireball: a short ember streak along its new heading with the ghast's
     * shot.
     */
    static void blastRider(CueKit k) {
        int phase = k.integer("phase", 0);
        if (phase == 1) {
            Vec3 floor = floorUnder(k);
            Looks.wave(k, 0, floor.add(0.0D, 0.05D, 0.0D), 0.4D, RIDER_RING * 2.0D, 0, 6, 3, SkillMaterial.NETHER_EMBER.packed());
            if (k.at(0)) {
                k.ring(k.brush("minecraft:flame"), floor.add(0.0D, 0.1D, 0.0D), RIDER_RING, 16, 0.08D, 0.02D);
                k.scatter(k.brush("minecraft:large_smoke"), floor.add(0.0D, 0.4D, 0.0D), 6, 0.4D, 0.03D);
                k.sound("minecraft:entity.generic.explode", 0.6D, 1.2D);
            }
            return;
        }
        if (phase == 2) {
            Vec3 aim = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 1.0D));
            MotionArt.thrust(k, 0, k.anchor(), k.anchor().add(aim.multiply(2.0D)), 0.08D, 0, 5, SkillMaterial.NETHER_EMBER.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.ghast.shoot", 0.6D, 1.1D);
            }
            return;
        }
        int sparks = (int) Math.max(2.0D, Math.min(6.0D, 2.0D + k.number("power", 1.0D)));
        if (k.at(0)) {
            MotionArt.impact(k, 0, k.anchor(), 0.8D, 0, 4, SkillMaterial.NETHER_EMBER.packed());
            k.scatter(k.brush("minecraft:large_smoke"), k.anchor(), 6, 0.4D, 0.03D);
            k.sound("minecraft:entity.firework_rocket.launch", 0.5D, 0.9D);
        }
        if (k.age() < RIDER_TICKS && k.every(2)) {
            k.scatter(k.brush("minecraft:flame"), k.anchor(), sparks, 0.25D, 0.02D);
            k.point(k.dust(SkillMaterial.NETHER_CRUST, 0.7F), k.anchor(), new Vec3(k.gauss(0.01D), -0.02D, k.gauss(0.01D)));
        }
    }

    private static Vec3 floorUnder(CueKit k) {
        Vec3 ground = k.groundAt(k.anchor());
        return ground == null ? k.anchor() : ground;
    }
}
