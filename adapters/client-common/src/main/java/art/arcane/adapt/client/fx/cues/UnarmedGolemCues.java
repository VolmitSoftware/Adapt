package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Unarmed and Golemancy mutation cues: the throw in Unarmed linen, the golem's iron and rune where it catches,
 * slams and lands.
 */
final class UnarmedGolemCues {
    private static final Rgb IRON_RGB = SkillMaterial.GOLEMANCY_IRON;
    private static final Rgb RUNE_RGB = SkillMaterial.GOLEMANCY_RUNE;
    private static final Rgb COPPER_RGB = SkillMaterial.GOLEMANCY_COPPER;
    private static final Rgb LINEN_RGB = SkillMaterial.UNARMED_LINEN;
    static final int IRON = IRON_RGB.packed();
    static final int LINEN = LINEN_RGB.packed();
    private static final int QUAKE_TICKS = 10;
    private static final int RING_POINTS = 12;

    private UnarmedGolemCues() {
    }

    static void register(CueSet cues) {
        cues.timed("golem_catch", 40, UnarmedGolemCues::catchTrail);
        cues.cue("golem_catch_slam", 8, UnarmedGolemCues::catchSlam);
        cues.cue("squad_finisher", 8, UnarmedGolemCues::squadFinisher);
        cues.cue("squad_stack", 6, UnarmedGolemCues::squadStack);
        cues.cue("golem_quake", QUAKE_TICKS, UnarmedGolemCues::quake);
    }

    /** Golem Catch: an iron-grey trail follows the creature as it curves toward the golem. */
    static void catchTrail(CueKit k) {
        Vec3 body = k.at(0.0D, 0.6D, 0.0D);
        Vec3 motion = k.motion();
        MotionArt.gust(k, 0, body.subtract(motion.multiply(k.age())), motion.lengthSquared() > 1.0E-4D ? motion : k.heading(), 0.2D,
                0.9D, 0, 7, IRON);
        if (motion.lengthSquared() > 0.01D) {
            MotionArt.thrust(k, 1, body.subtract(motion.multiply(2.0D)), body, 0.12D, 0, k.lifetime(), LINEN);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.5D, 1.2D);
        }
    }

    /** Golem Catch: the golem's arm comes down on the creature and a dust ring leaves the ground under it. */
    static void catchSlam(CueKit k) {
        Vec3 ground = k.ground();
        Vec3 arm = k.vector("golem", k.at(0.0D, 2.0D, 0.0D));
        MotionArt.thrust(k, 0, arm, k.at(0.0D, 0.8D, 0.0D), 0.18D, 0, 4, IRON);
        MotionArt.gust(k, 1, ground, 0.3D, 1.8D, 0, 8, IRON);
        if (k.at(0)) {
            k.cone(k.brush("rock_chip").tint(IRON_RGB), ground, Vec3.UP, 70.0D, k.count(10), 0.15D, 0.3D);
            k.sound("minecraft:entity.iron_golem.attack", 0.8D, 0.9D);
            k.sound("minecraft:entity.generic.explode", 0.25D, 1.4D);
        }
    }

    /** Squad Finisher: the golem's eyes flash and a dust ring bursts under the creature it slams. */
    static void squadFinisher(CueKit k) {
        Vec3 ground = k.ground();
        Vec3 eyes = k.vector("golem", k.at(0.0D, 2.0D, 0.0D));
        Vec3 toward = CueKit.flat(k.anchor().subtract(eyes));
        Vec3 side = CueKit.side(toward.lengthSquared() > 1.0E-6D ? toward.normalize() : k.heading());
        MotionArt.gust(k, 0, ground, 0.3D, 1.6D, 0, 8, IRON);
        if (k.at(0)) {
            k.point(k.brush("knuckle_spark").tint(RUNE_RGB), eyes.add(side.multiply(0.12D)), Vec3.ZERO);
            k.point(k.brush("knuckle_spark").tint(RUNE_RGB), eyes.subtract(side.multiply(0.12D)), Vec3.ZERO);
            k.cone(k.brush("rock_chip").tint(IRON_RGB), ground, Vec3.UP, 70.0D, k.count(8), 0.12D, 0.25D);
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 1.0D);
        }
    }

    /** Squad Finisher: knuckle sparks run along the line from the golem that hit to the player it feeds. */
    static void squadStack(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("player", from.add(0.0D, 1.0D, 0.0D));
        Vec3 span = to.subtract(from);
        int age = k.age();
        for (int spark = 0; spark < 3; spark++) {
            double along = Math.min(1.0D, (age + spark * 0.5D) / 5.0D);
            k.point(k.brush("knuckle_spark").tint(LINEN_RGB), from.add(span.multiply(along)), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.knockback", 0.3D, 1.6D);
        }
    }

    /** Golem Toss: a crater ring of chips spreads to the quake's radius and a dust wave rolls out under it. */
    static void quake(CueKit k) {
        Vec3 ground = k.ground();
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        double reach = radius * Math.min(1.0D, (k.age() + 1.0D) / (QUAKE_TICKS * 0.6D));
        MotionArt.gust(k, 0, ground, 0.4D, radius, 0, QUAKE_TICKS, IRON);
        if (k.age() < QUAKE_TICKS - 2) {
            for (int chip = 0; chip < RING_POINTS; chip++) {
                double turn = 2.0D * Math.PI * chip / RING_POINTS;
                Vec3 edge = ground.add(Math.cos(turn) * reach, 0.05D, Math.sin(turn) * reach);
                k.point(k.brush("rock_chip").tint(COPPER_RGB), edge, new Vec3(0.0D, 0.1D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.5D, 0.8D);
            k.sound("minecraft:block.anvil.land", 0.6D, 0.7D);
        }
    }
}
