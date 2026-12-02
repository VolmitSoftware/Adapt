package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's short beats: a crystal broken, a stare turned aside and a shot sent back through a blink. */
final class RiftMomentCues {
    private static final double AT_REST = 0.03D;

    private RiftMomentCues() {
    }

    static void register(CueSet cues) {
        cues.cue("crystal_break", 14, RiftMomentCues::crystalBreak);
        cues.cue("visage", 8, RiftMomentCues::visage);
        cues.cue("blink_bulwark_trail", 1, RiftMomentCues::blinkBulwarkTrail);
    }

    /** An end crystal broken: its shards fly up and out, then the hole it leaves pulls a ring of void shut. */
    static void crystalBreak(CueKit k) {
        Vec3 heart = k.anchor().add(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            RiftArt.fling(k, heart, Vec3.UP, 75.0D, 14, 0.12D, 0.3D);
            k.sound("minecraft:block.beacon.activate", 0.5D, 1.4D);
            k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.9D);
        }
        if (k.during(3, 11) && k.every(2)) {
            double closing = 1.0D - (k.age() - 3.0D) / 9.0D;
            k.ring(k.brush(RiftArt.TEAR, "minecraft:reverse_portal"), heart, 0.4D + 1.4D * closing, 8, -0.07D, 0.0D);
        }
        if (k.during(8, 13)) {
            k.point(k.brush(RiftArt.MOTE, "minecraft:portal"), heart.add(k.gauss(0.15D), 0.0D, k.gauss(0.15D)), new Vec3(0.0D, 0.05D, 0.0D));
        }
    }

    /**
     * An enderman's stare turned aside: a slit of void in front of its eyes pinches shut. Round the pearl bearer
     * (flag {@code bearer}) a few void motes lift off the body instead, not drawn in the bearer's own eyes.
     */
    static void visage(CueKit k) {
        if (k.flag("bearer")) {
            if (k.at(0) && !k.firstPersonActor()) {
                k.ring(k.brush(RiftArt.MOTE, "minecraft:reverse_portal"), k.anchor().add(0.0D, 1.0D, 0.0D), 0.45D, 3, 0.0D, 0.03D);
            }
            return;
        }
        Vec3 toward = RiftArt.unit(CueKit.flat(k.vector("direction", Vec3.ZERO)), new Vec3(0.0D, 0.0D, 1.0D));
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.ambient", 0.3D, 0.7D);
        }
        if (k.every(2)) {
            double open = 1.0D - k.progress();
            RiftArt.tear(k, k.anchor().add(toward.multiply(0.45D)), toward, 0.5D, 0.5D, open, 6, 0.0D);
        }
    }

    /** A shot sent back through a blink: a thread of void drawn out behind it for as long as it flies. */
    static void blinkBulwarkTrail(CueKit k) {
        Vec3 motion = k.motion();
        if (motion.lengthSquared() < AT_REST * AT_REST) {
            return;
        }
        Vec3 back = motion.multiply(-0.12D);
        k.point(k.brush(RiftArt.THREAD, "minecraft:end_rod").tint(RiftArt.VOID), k.anchor(), back);
        if (k.every(2)) {
            k.point(k.brush(RiftArt.MOTE, "minecraft:portal"), k.anchor().add(k.gauss(0.08D), k.gauss(0.08D), k.gauss(0.08D)), back);
        }
    }
}
