package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for Taken Back and Second Hand. */
final class RiftChronosCues {
    private static final int TAKEN_LIFE = 16;
    private static final int HEARTS_LIFE = 8;
    private static final int SECOND_LIFE = 10;
    private static final double HAND_REACH = 0.95D;
    private static final double HAND_STEP_DEGREES = 30.0D;
    private static final double HEART_RING = 1.3D;
    private static final double MOST_HEARTS = 6.0D;

    private RiftChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("taken_back", TAKEN_LIFE, RiftChronosCues::takenBack);
        cues.cue("second_hand", SECOND_LIFE, RiftChronosCues::secondHand);
    }

    /**
     * The health you had comes back: a long white hand and a short violet one sweep backward round the chest, and hearts
     * ({@code amount} of health, up to six) are drawn in from a ring into the body.
     */
    private static void takenBack(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.7D, 0.6D);
            k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.6D);
        }
        double degrees = 90.0D - HAND_STEP_DEGREES * k.age();
        k.line(k.dust(SkillMaterial.RIFT_PINPRICK, 0.9F), chest, chest.add(ChronosArt.spoke(degrees).multiply(HAND_REACH)), 7, Vec3.ZERO);
        k.line(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.9F), chest,
                chest.add(ChronosArt.spoke(degrees * 0.25D).multiply(HAND_REACH * 0.6D)), 4, Vec3.ZERO);
        if (k.age() < HEARTS_LIFE) {
            int hearts = (int) Math.max(1.0D, Math.min(MOST_HEARTS, k.number("amount", 2.0D) * 0.5D));
            double left = 1.0D - k.age() / (double) HEARTS_LIFE;
            for (int heart = 0; heart < hearts; heart++) {
                double angle = Math.toRadians(360.0D * heart / hearts + 40.0D * k.age());
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 from = chest.add(out.multiply(HEART_RING * left)).add(0.0D, 0.3D * left, 0.0D);
                k.point(k.brush("minecraft:heart", "minecraft:heart"), from, out.multiply(-HEART_RING / HEARTS_LIFE));
            }
        }
    }

    /**
     * The shade of you at the blink's start. When it appears ({@code default}) a grey figure stands up out of reverse
     * portal motes. Each echo ({@code echo}, with the path to the mob in {@code dx}, {@code dy}, {@code dz}) the
     * figure flickers in and cuts across toward it. When its time ends ({@code end}) it breaks into small white motes.
     */
    private static void secondHand(CueKit k) {
        Vec3 feet = k.at(0.0D, -1.0D, 0.0D);
        if (k.flag("end")) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.7F), k.anchor(), 10, 0.35D, 0.03D);
                k.sound("minecraft:block.amethyst_block.break", 0.4D, 1.5D);
            }
            return;
        }
        if (k.flag("echo")) {
            Vec3 path = ChronosArt.path(k);
            if (k.at(0)) {
                ChronosArt.ghost(k, feet, 1.8D, Vec3.ZERO, 0.5D);
                RiftArt.slash(k, k.anchor(), RiftArt.unit(CueKit.flat(path), k.heading()), 0.8D, 140.0D, SkillMaterial.RIFT_VIOLET.packed());
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.2D);
            }
            if (k.at(2)) {
                k.line(k.brush("minecraft:crit"), k.anchor(), k.anchor().add(path), 6, Vec3.ZERO);
            }
            return;
        }
        if (k.at(0)) {
            ChronosArt.ghost(k, feet, 1.8D, Vec3.ZERO, 0.6D);
            k.scatter(k.brush("minecraft:reverse_portal"), k.anchor(), 8, 0.4D, 0.04D);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 0.7D);
        }
    }
}
