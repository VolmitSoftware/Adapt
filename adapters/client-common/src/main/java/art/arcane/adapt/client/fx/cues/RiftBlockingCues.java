package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for Rift Wall and Stepping Between. */
final class RiftBlockingCues {
    private static final int WALL_LIFE = 24;
    private static final int RETURN_LIFE = 8;
    private static final int THROW_LIFE = 10;
    private static final int OPEN_LIFE = 10;
    private static final int TETHER_LIFE = 12;
    private static final double WALL_HEIGHT = 2.0D;

    private RiftBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rift_wall", WALL_LIFE, RiftBlockingCues::riftWall);
        cues.cue("stepping_between", TETHER_LIFE, RiftBlockingCues::steppingBetween);
    }

    /**
     * The planted wall shimmers with a slow violet swirl on its glass. A returned shot leaves a short violet trail from
     * the glass toward its shooter; a thrown mob closes a tear where it stood and opens one where it lands.
     */
    private static void riftWall(CueKit k) {
        if (k.flag("return")) {
            returned(k);
            return;
        }
        if (k.flag("throw")) {
            thrown(k);
            return;
        }
        Vec3 facing = RiftArt.unit(CueKit.flat(k.vector("facing", Vec3.ZERO)), k.heading());
        Vec3 along = RiftArt.unit(k.vector("along", Vec3.ZERO), CueKit.side(facing));
        double width = Math.max(1.0D, Math.min(9.0D, k.number("width", 3.0D)));
        double swell = k.envelope(4, 8);
        if (swell <= 0.0D) {
            return;
        }
        Vec3 front = k.anchor().add(facing.multiply(0.55D));
        RiftArt.tear(k, front, facing, WALL_HEIGHT, width * 0.9D, 0.55D * swell, SkillMaterial.RIFT_VIOLET.packed());
        if (k.every(4)) {
            double turn = k.age() * 0.35D;
            double across = Math.sin(turn) * width * 0.4D;
            double up = (Math.cos(turn * 0.7D) * 0.5D) * WALL_HEIGHT * 0.4D;
            k.point(k.dust(SkillMaterial.RIFT_VIOLET, 0.8F), front.add(along.multiply(across)).add(0.0D, up, 0.0D),
                    new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    private static void returned(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path == null) {
            return;
        }
        Vec3 from = k.anchor();
        if (k.at(0)) {
            RiftArt.streak(k, from, from.add(path), SkillMaterial.RIFT_VIOLET.packed());
            k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.7F), from, 4, 0.15D, 0.03D);
            k.sound("minecraft:item.shield.block", 0.7D, 1.2D);
        }
    }

    private static void thrown(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path == null) {
            return;
        }
        Vec3 facing = RiftArt.unit(CueKit.flat(path), k.heading());
        Vec3 from = k.anchor();
        Vec3 to = from.add(path);
        if (k.at(0)) {
            RiftArt.tear(k, from, facing, 1.8D, 0.7D, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.1D);
        }
        if (k.at(2)) {
            RiftArt.tear(k, to, facing, 1.8D, 0.7D, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
            k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.8F), to, 4, 0.25D, 0.03D);
        }
    }

    /**
     * A violet seam opens at the ally's side and the guard steps out of it shield first. While the cover lasts a faint
     * line of portal motes runs from the shield to the ally's feet.
     */
    private static void steppingBetween(CueKit k) {
        if (k.flag("thud")) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.7F), k.anchor(), 3, 0.2D, 0.03D);
                k.sound("minecraft:item.shield.block", 0.8D, 1.1D);
            }
            return;
        }
        if (k.flag("open")) {
            Vec3 facing = RiftArt.unit(CueKit.flat(k.vector("facing", Vec3.ZERO)), k.heading());
            if (k.at(0)) {
                RiftArt.tear(k, k.anchor(), facing, 2.0D, 0.8D, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
                k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.3D);
            }
            if (k.at(1)) {
                k.sound("minecraft:item.shield.block", 0.7D, 1.0D);
            }
            return;
        }
        Vec3 path = RiftArt.path(k);
        if (path != null && k.every(3)) {
            Vec3 from = k.anchor();
            for (int step = 1; step <= 4; step++) {
                k.point(k.dust(SkillMaterial.RIFT_VIOLET, 0.6F), from.add(path.multiply(step / 5.0D)), Vec3.ZERO);
            }
        }
    }
}
