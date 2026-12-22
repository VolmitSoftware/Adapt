package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for the abilities it leads with Agility: Running Blink, Slip Through and Skywalk. */
final class RiftAgilityCues {
    private static final int RING_TICKS = 10;
    private static final int MAX_PITCH_STEPS = 5;
    private static final double STEP_PITCH = 0.15D;

    private RiftAgilityCues() {
    }

    static void register(CueSet cues) {
        cues.cue("running_blink", 1, RiftAgilityCues::runningBlink);
        cues.cue("skywalk", 1, RiftAgilityCues::skywalk);
        cues.cue("slip_through", 8, RiftAgilityCues::slipThrough);
    }

    /** A blink lands at a run: wind streaks run on along the heading from the arrival. */
    private static void runningBlink(CueKit k) {
        Vec3 heading = RiftArt.unit(CueKit.flat(k.vector("direction", Vec3.ZERO)), k.heading());
        Vec3 side = CueKit.side(heading);
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        for (int lane = -1; lane <= 1; lane++) {
            Vec3 arrival = chest.add(side.multiply(0.3D * lane));
            Vec3 behind = arrival.subtract(heading.multiply(lane == 0 ? 3.2D : 2.4D));
            int tint = lane == 0 ? SkillMaterial.AGILITY_AIR.packed() : SkillMaterial.RIFT_VIOLET.packed();
            RiftArt.streak(k, behind, arrival, tint);
        }
        RiftArt.fling(k, chest, heading.multiply(-1.0D), 25.0D, 6, 0.04D, 0.16D);
        k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.7D);
        k.sound("minecraft:entity.wind_charge.wind_burst", 0.25D, 1.4D);
    }

    /** A blow passes through: a violet after-image stands where the runner was, with a flicker of void dust. */
    private static void slipThrough(CueKit k) {
        MotionArt.afterimage(k, 0, k.anchor(), Vec3.ZERO, 0, 8, SkillMaterial.RIFT_VIOLET.packed());
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:reverse_portal"), k.at(0.0D, 1.0D, 0.0D), 8, 0.3D, 0.05D);
            k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.9F), k.at(0.0D, 1.0D, 0.0D), 6, 0.35D, 0.02D);
            k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.9D);
            k.sound("minecraft:entity.player.attack.nodamage", 0.4D, 1.0D);
        }
    }

    /** A mid-air blink: a ring marks the point left and one the point reached, with a cloud puff for the refill. */
    private static void skywalk(CueKit k) {
        Vec3 arrival = k.at(0.0D, 0.9D, 0.0D);
        Vec3 start = RiftArt.pathEnd(k).add(0.0D, 0.9D, 0.0D);
        int violet = SkillMaterial.RIFT_VIOLET.packed();
        MeshArt.ring(k, MeshArt.RIPPLE, start, 0.5D, 0.06D, 0.14D, RING_TICKS, violet);
        MeshArt.ring(k, MeshArt.RIPPLE, arrival, 0.35D, 0.05D, 0.12D, RING_TICKS - 2, SkillMaterial.AGILITY_AIR.packed());
        if (RiftArt.path(k) != null) {
            RiftArt.streak(k, start, arrival, violet);
        }
        k.scatter(k.brush("minecraft:cloud"), k.at(0.0D, 0.1D, 0.0D), 5, 0.3D, 0.02D);
        int step = Math.min(k.integer("step", 1), MAX_PITCH_STEPS);
        k.sound("minecraft:entity.enderman.teleport", 0.3D, 1.4D);
        k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.0D + STEP_PITCH * step);
    }
}
