package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Hunter: Hunting Skull's launch and blood-red wake, Firebrand Quarry's ember brand on a marked creature
 * and Kindled Ramp's arc of flame from a kill to the next burning target.
 */
final class NetherPairCuesH {
    static final int WAKE_TICKS = 6;
    static final int MARK_TICKS = 160;
    static final int ARC_TICKS = 10;
    private static final double WAKE_LENGTH = 1.4D;
    private static final double ARC_LIFT = 0.7D;
    private static final int ARC_POINTS = 6;

    private NetherPairCuesH() {
    }

    static void register(CueSet cues) {
        cues.cue("hunting_skull", WAKE_TICKS, NetherPairCuesH::huntingSkull);
        cues.timed("firebrand_quarry", MARK_TICKS, NetherPairCuesH::firebrandQuarry);
        cues.cue("kindled_ramp", ARC_TICKS, NetherPairCuesH::kindledRamp);
    }

    /**
     * Hunting Skull. The skull leaves the hand in a puff of black smoke with a ring of blood-red dust; in flight a short
     * red cord and a few smoke wisps trail behind it along its heading.
     */
    static void huntingSkull(CueKit k) {
        Vec3 heading = k.vector("to", new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 ahead = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        if (k.flag("launch")) {
            Vec3 muzzle = k.anchor();
            k.scatter(k.brush("minecraft:large_smoke", "minecraft:smoke"), muzzle, k.count(6), 0.2D, 0.04D);
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.9F), muzzle, k.count(6), 0.25D, 0.06D);
            if (k.at(0)) {
                k.sound("minecraft:entity.wither.shoot", 0.5D, 1.2D);
                k.sound("minecraft:entity.wolf.howl", 0.25D, 0.9D);
            }
            return;
        }
        double fade = k.envelope(1, 4);
        Vec3 tail = k.anchor().subtract(ahead.multiply(WAKE_LENGTH));
        Looks.tether(k, 0, tail, k.anchor(), 0.05D, 0.8D * fade, SkillMaterial.HUNTER_BLOOD.packed());
        if (k.every(2)) {
            k.point(k.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), k.anchor().subtract(ahead.multiply(0.5D)), ahead.multiply(-0.02D));
            k.point(k.brush("minecraft:smoke"), k.anchor().subtract(ahead.multiply(0.8D)).add(k.gauss(0.05D), k.gauss(0.05D), k.gauss(0.05D)),
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    /**
     * Firebrand Quarry. A ring of small flames stands at the marked creature's feet for as long as the mark lasts and
     * embers lift off its body, leaving a faint trail along its path; the mark lands with a soft blaze breath.
     */
    static void firebrandQuarry(CueKit k) {
        double fade = k.envelope(3, 8);
        ElementLooks.flames(k, 0, k.ground(), 0.35D, 0.45D * fade, 0.8D * fade, false);
        if (k.every(3) && fade > 0.2D) {
            k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.2D), 0.3D, k.gauss(0.2D)), new Vec3(0.0D, 0.05D, 0.0D));
        }
        if (k.every(8) && fade > 0.2D) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER), k.ground().add(0.0D, 0.1D, 0.0D), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.ambient", 0.3D, 1.2D);
        }
    }

    /**
     * Kindled Ramp. A cord of flame arcs from the corpse to the next burning creature, ember wisps riding it, and ends in
     * a small burst of flame on the new quarry.
     */
    static void kindledRamp(CueKit k) {
        Vec3 span = k.vector("to", Vec3.ZERO);
        if (span.lengthSquared() < 1.0E-4D) {
            return;
        }
        Vec3 from = k.anchor().add(0.0D, 0.5D, 0.0D);
        double reach = Shells.ease((k.age() + 1.0D) / 5.0D);
        double fade = k.envelope(1, 5);
        Vec3 apex = from.add(span.multiply(0.5D * reach)).add(0.0D, ARC_LIFT * reach, 0.0D);
        Vec3 end = from.add(span.multiply(reach));
        Looks.tether(k, 0, from, apex, 0.07D, 0.9D * fade, SkillMaterial.NETHER_EMBER.packed());
        Looks.tether(k, 1, apex, end, 0.07D, 0.9D * fade, SkillMaterial.NETHER_EMBER.packed());
        if (k.every(2) && k.age() < 5) {
            for (int i = 1; i <= ARC_POINTS; i++) {
                double t = reach * i / ARC_POINTS;
                Vec3 on = from.add(span.multiply(t)).add(0.0D, ARC_LIFT * Math.sin(Math.PI * t), 0.0D);
                k.point(k.brush("adapt:ember", "minecraft:flame"), on, new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
        if (k.at(5)) {
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), from.add(span), k.count(6), 0.3D, 0.08D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.shoot", 0.25D, 1.5D);
        }
    }
}
