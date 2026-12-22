package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for the abilities it leads with Discovery: Waystones, Horizon Leap and Far Glance. */
final class RiftDiscoveryCues {
    private static final int LEAP_LIFE = 14;
    private static final int GLANCE_LIFE = 16;
    private static final int ARRIVAL_LIFE = 10;
    private static final double[] EYE_OPENNESS = {0.3D, 0.7D, 1.0D, 1.0D, 1.0D, 1.0D, 0.6D, 0.2D, 0.6D, 1.0D, 1.0D, 0.7D, 0.4D, 0.2D};
    private static final double COLUMN_HEIGHT = 7.0D;
    private static final double STAR_DROP = 10.0D;
    private static final double EYE_HEIGHT = 0.3D;
    private static final double EYE_WIDTH = 1.1D;
    private static final double MAX_RING = 24.0D;

    private RiftDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("horizon_leap", LEAP_LIFE, RiftDiscoveryCues::horizonLeap);
        cues.cue("far_glance", GLANCE_LIFE, RiftDiscoveryCues::farGlance);
        cues.cue("waystone_arrival", ARRIVAL_LIFE, RiftDiscoveryCues::waystoneArrival);
    }

    /**
     * Where the leap starts ({@code depart}) a tall violet column stands from the feet and thins away. Where it ends a
     * star of end rod light falls from above onto the landing and leaves a brass ring on the ground.
     */
    private static void horizonLeap(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.1D, 0.0D);
        if (k.flag("depart")) {
            if (k.at(0)) {
                k.sound("minecraft:entity.ender_eye.launch", 0.6D, 0.8D);
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 0.6D);
            }
            double thin = k.envelope(2, 8);
            if (thin > 0.0D) {
                Vec3 top = feet.add(0.0D, COLUMN_HEIGHT * thin, 0.0D);
                k.line(k.dust(SkillMaterial.RIFT_VIOLET, 1.0F), feet, top, 14, Vec3.ZERO);
                k.line(k.dust(SkillMaterial.RIFT_PINPRICK, 0.6F), feet, top, 6, Vec3.ZERO);
            }
            return;
        }
        double fall = Math.min(1.0D, k.age() / 6.0D);
        Vec3 star = feet.add(0.0D, STAR_DROP * (1.0D - fall), 0.0D);
        if (k.age() < 6) {
            k.line(k.brush("minecraft:end_rod"), star, star.add(0.0D, 1.6D, 0.0D), 4, new Vec3(0.0D, -0.05D, 0.0D));
        }
        if (k.at(6)) {
            k.ring(k.dust(SkillMaterial.DISCOVERY_BRASS, 1.0F), feet, 1.4D, 18, 0.0D, 0.02D);
            k.scatter(k.dust(SkillMaterial.RIFT_VIOLET, 0.8F), feet, 8, 0.5D, 0.05D);
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.3D);
        }
    }

    /**
     * An eye opens above where the pearl landed: a violet lid with a cyan glint, blinking once, over a ground ring of
     * the scouted {@code radius}.
     */
    private static void farGlance(CueKit k) {
        double radius = Math.max(1.0D, Math.min(MAX_RING, k.number("radius", 12.0D)));
        if (k.at(0)) {
            k.sound("minecraft:entity.ender_eye.death", 0.5D, 1.2D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.5D);
        }
        double lid = k.age() < EYE_OPENNESS.length ? EYE_OPENNESS[k.age()] : 0.0D;
        if (lid > 0.0D) {
            Vec3 eye = k.at(0.0D, 1.6D, 0.0D);
            k.ring(k.dust(SkillMaterial.RIFT_VIOLET, 0.9F), eye, EYE_WIDTH * lid, 18, 0.0D, 0.0D);
            k.ring(k.dust(SkillMaterial.RIFT_VIOLET, 0.7F), eye, EYE_WIDTH * 0.6D * lid, 10, 0.0D, 0.0D);
            k.point(k.dust(SkillMaterial.DISCOVERY_GLINT, 1.0F), eye.add(0.0D, EYE_HEIGHT * lid, 0.0D), Vec3.ZERO);
        }
        double sweep = k.envelope(2, 8);
        if (sweep > 0.0D && k.every(2)) {
            k.ring(k.dust(SkillMaterial.RIFT_VIOLET, 0.8F), k.at(0.0D, 0.1D, 0.0D), radius * sweep, (int) (radius * 3.0D) + 12,
                0.0D, 0.0D);
        }
    }

    /** A waystone trip ends: a brass ring and a violet pop at the feet. */
    private static void waystoneArrival(CueKit k) {
        if (k.at(0)) {
            RiftArt.pop(k, k.at(0.0D, 0.6D, 0.0D), 0.1D, 0.5D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
        }
        double rise = Math.min(1.0D, k.age() / 5.0D);
        if (k.every(2)) {
            k.ring(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.9F), k.at(0.0D, 0.1D, 0.0D), 0.4D + 1.0D * rise, 14, 0.0D, 0.0D);
        }
    }
}
