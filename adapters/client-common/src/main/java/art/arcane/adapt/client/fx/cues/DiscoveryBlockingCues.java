package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Blocking: a pale glint of Discovery on the shield, Blocking's glass on what it stops. */
final class DiscoveryBlockingCues {
    private static final int ARC_KNOTS = 6;
    private static final double ARC_SPAN = 110.0D;
    private static final double ARC_RADIUS = 0.95D;

    private DiscoveryBlockingCues() {
    }

    /**
     * Known Habits: a pale arc flashes on the side of the shield the hit came from, a glint rides its middle and a few
     * glass sparks fly off outward, with the shield's block sound.
     */
    static void knownHabits(CueKit k) {
        Vec3 from = CueKit.flat(k.vector("from", Vec3.ZERO));
        Vec3 dir = from.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : from.normalize();
        double strength = Looks.strength(k, 3.0D, 6.0D);
        Vec3[] knots = new Vec3[ARC_KNOTS];
        for (int knot = 0; knot < ARC_KNOTS; knot++) {
            double turn = -ARC_SPAN * 0.5D + ARC_SPAN * knot / (ARC_KNOTS - 1);
            knots[knot] = CueKit.turn(dir, turn).multiply(ARC_RADIUS).add(0.0D, FxAnchors.SHIELD_HEIGHT, 0.0D);
        }
        MeshArt.taper(k, 0, DiscoveryArt.GLINT, 0.09D, strength, knots);
        Vec3 middle = k.at(0.0D, FxAnchors.SHIELD_HEIGHT, 0.0D).add(dir.multiply(ARC_RADIUS));
        DiscoveryArt.star(k, 1, middle, 0.1D, k.nearCamera(middle) * DiscoveryArt.envelope(k.age(), 0, 1, 5, 3));
        if (k.at(1)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit").tint(SkillMaterial.BLOCKING_GLASS), middle, dir, 35.0D, 4,
                    0.08D, 0.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.9D, 1.0D);
        }
    }

    /**
     * Lesson Learned: experience-green sparks scatter off the shield and a green line sweeps across its face. The
     * Perfect Guard flash and the block sound come from Blocking's own parry cue.
     */
    static void lessonLearned(CueKit k) {
        Vec3 shield = k.shieldPoint(false);
        Vec3 look = k.heading();
        Vec3 side = CueKit.side(look);
        Vec3 local = shield.subtract(k.anchor());
        double strength = Looks.strength(k, 3.0D, 6.0D);
        Vec3[] knots = new Vec3[5];
        for (int knot = 0; knot < knots.length; knot++) {
            double across = -1.0D + 2.0D * knot / (knots.length - 1);
            knots[knot] = local.add(side.multiply(0.4D * across)).add(0.0D, 0.18D * (1.0D - across * across) - 0.1D, 0.0D);
        }
        MeshArt.taper(k, 0, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), 0.07D, strength, knots);
        if (k.at(0)) {
            k.scatter(k.brush("adapt:insight_mote", "minecraft:happy_villager").tint(SkillMaterial.ENCHANTING_EXPERIENCE), shield,
                    8, 0.25D, 0.05D);
        }
        if (k.at(1)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit").tint(SkillMaterial.ENCHANTING_EXPERIENCE), shield, look, 45.0D, 5,
                    0.08D, 0.22D);
        }
    }
}
