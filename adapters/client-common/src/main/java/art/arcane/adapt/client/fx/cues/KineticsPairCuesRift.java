package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Rift mutation: Blink Smash and Void Shove. */
final class KineticsPairCuesRift {
    static final int BLINK_SMASH_TICKS = 14;
    static final int VOID_SHOVE_TICKS = 10;
    /** Tick the purple flash over the target gives way to the ring on the ground under it. */
    private static final int RING_START = 6;
    private static final int RING_END = 11;
    private static final int RING_FADE = 3;
    private static final int FLASH_START = 1;
    private static final int ARRIVE_START = 2;

    private KineticsPairCuesRift() {
    }

    static void register(CueSet cues) {
        cues.cue("blink_smash", BLINK_SMASH_TICKS, KineticsPairCuesRift::blinkSmash);
        cues.cue("void_shove", VOID_SHOVE_TICKS, KineticsPairCuesRift::voidShove);
    }

    /**
     * Blink Smash from the start of the blink: ender light collapses into the start point, a purple flash stands over
     * the target for about 0.3 s, then a ground ring runs out under it where the smash lands.
     */
    static void blinkSmash(CueKit k) {
        Vec3 offset = offset(k);
        Vec3 axis = axis(k, offset);
        Vec3 far = k.anchor().add(offset);
        int rift = SkillMaterial.RIFT_VIOLET.packed();
        KineticStrokes.INGRESS.draw(k, k.anchor(), axis, 1, rift, 0);
        KineticStrokes.EGRESS.draw(k, far, axis, 1, rift, FLASH_START);
        Looks.wave(k, 0, far.add(0.0D, -k.number("drop", 3.0D) + 0.05D, 0.0D), 0.3D, 2.5D, RING_START, RING_END, RING_FADE,
                SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            k.cone(k.brush("minecraft:reverse_portal"), k.anchor(), Vec3.UP, 50.0D, 8, 0.05D, 0.2D);
            k.sound("minecraft:entity.enderman.teleport", 0.8D, 0.6D);
        }
    }

    /**
     * Void Shove at the creature's old spot: its outline tears out in a ribbon of rift light and a second ribbon opens
     * where it lands, with portal motes at both ends.
     */
    static void voidShove(CueKit k) {
        Vec3 offset = offset(k);
        Vec3 axis = axis(k, offset);
        Vec3 far = k.anchor().add(offset);
        int rift = SkillMaterial.RIFT_VIOLET.packed();
        KineticStrokes.INGRESS.draw(k, k.anchor(), axis, 1, rift, 0);
        KineticStrokes.EGRESS.draw(k, far, axis, 1, rift, ARRIVE_START);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:reverse_portal"), k.anchor(), Vec3.UP, 60.0D, 8, 0.05D, 0.2D);
            k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.2D);
        }
        if (k.at(ARRIVE_START)) {
            k.scatter(k.brush("minecraft:portal"), far, 8, 0.3D, 0.1D);
        }
    }

    private static Vec3 offset(CueKit k) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    private static Vec3 axis(CueKit k, Vec3 offset) {
        return offset.lengthSquared() < 1.0E-6D ? k.heading() : offset.normalize();
    }
}
