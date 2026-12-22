package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Taming leading Blocking: Living Shields' returned shot and pin, Phalanx's links, blocked hits and pull, and Answering
 * Pack's ring at the shield and each pet's leap. Taming's hide and gold carry the pets, Blocking's glass and slate what
 * the shield does.
 */
final class TamingBlockingCues {
    private static final int HIDE = SkillMaterial.TAMING_HIDE.packed();
    private static final int GOLD = SkillMaterial.TAMING_GOLD.packed();
    private static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final Id STREAK = Shells.texture("streak");
    private static final double RETURN_STREAK_BLOCKS = 3.0D;
    private static final double LEAP_STREAK_BLOCKS = 2.2D;

    private TamingBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("living_shields", 10, TamingBlockingCues::livingShields);
        cues.cue("phalanx", 12, TamingBlockingCues::phalanx);
        cues.cue("answering_pack", 14, TamingBlockingCues::answeringPack);
    }

    /** A returned shot streaks from the catching pet toward the shooter; a pin cracks glass round the pinned creature. */
    static void livingShields(CueKit k) {
        if ("pin".equals(k.args().text("kind", "return"))) {
            pin(k);
            return;
        }
        Vec3 flight = k.vector("direction", Vec3.UP);
        Vec3 toward = flight.lengthSquared() < 1.0E-6D ? Vec3.UP : flight.normalize();
        Vec3 chest = k.anchor();
        double drawn = Shells.ease((k.age() + 1.0D) / 3.0D);
        double fade = TamingPairCues.hold(k.age(), 4, 10);
        if (fade > 0.0D) {
            k.mesh(0, WorldMeshes.ribbon(STREAK, chest, new Vec3[]{Vec3.ZERO, toward.multiply(RETURN_STREAK_BLOCKS * 0.5D * drawn),
                            toward.multiply(RETURN_STREAK_BLOCKS * drawn)}, new double[]{0.07D, 0.06D, 0.02D})
                    .fades(1.0D, 0.7D, 0.0D).tint(GLASS).alpha(0.7D * fade));
            k.mesh(1, WorldMeshes.ribbon(STREAK, chest.add(0.0D, 0.05D, 0.0D), new Vec3[]{Vec3.ZERO,
                            toward.multiply(RETURN_STREAK_BLOCKS * 0.4D * drawn)}, new double[]{0.03D, 0.01D})
                    .fades(1.0D, 0.0D).tint(HIDE).alpha(0.6D * fade));
        }
        if (k.at(0)) {
            MotionArt.impact(k, 2, chest, 0.35D, 0, 6, GLASS);
            k.cone(k.brush("minecraft:enchanted_hit"), chest, toward, 30.0D, 5, 0.1D, 0.25D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.1D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.arrow.shoot", 0.5D, 1.2D);
            if (k.flag("repair")) {
                k.scatter(k.brush("minecraft:glow"), chest.add(0.0D, 0.2D, 0.0D), 3, 0.15D, 0.02D);
            }
        }
    }

    private static void pin(CueKit k) {
        Vec3 at = k.anchor();
        MotionArt.impact(k, 0, at, 0.5D, 0, 7, GLASS);
        MotionArt.gust(k, 1, k.ground(), 0.2D, 1.0D, 0, 8, SLATE);
        if (k.at(0)) {
            k.ring(k.brush("steel_spark").tint(SkillMaterial.BLOCKING_SLATE), at, 0.6D, 8, 0.1D, 0.05D);
            k.sound("minecraft:item.shield.block", 0.4D, 0.8D);
        }
    }

    /** Faint glass motes link the owner to a covered pet; a covered hit flashes at the pet; a pull kicks dust where it lands. */
    static void phalanx(CueKit k) {
        switch (k.args().text("kind", "link")) {
            case "block" -> block(k);
            case "pull" -> pull(k);
            default -> link(k);
        }
    }

    private static void link(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from.add(k.heading()));
        Vec3 span = to.subtract(from);
        double fade = TamingPairCues.hold(k.age(), 3, 10);
        if (fade > 0.0D && span.lengthSquared() > 1.0E-4D) {
            Vec3 lift = new Vec3(0.0D, 0.2D, 0.0D);
            k.mesh(0, WorldMeshes.ribbon(STREAK, from, new Vec3[]{Vec3.ZERO, span.multiply(0.5D).add(lift), span},
                    new double[]{0.02D, 0.03D, 0.02D}).fades(0.0D, 0.6D, 0.2D).tint(GLASS).alpha(0.35D * fade));
        }
        if (k.at(0)) {
            k.line(k.brush("minecraft:enchant"), from, to, 5, Vec3.ZERO);
        }
    }

    private static void block(CueKit k) {
        Vec3 chest = k.anchor();
        MotionArt.impact(k, 0, chest, 0.4D, 0, 6, GLASS);
        if (k.at(0)) {
            k.scatter(k.brush("steel_spark").tint(SkillMaterial.BLOCKING_SLATE), chest, 4, 0.25D, 0.1D);
            k.sound("minecraft:item.shield.block", 0.5D, 1.3D);
        }
    }

    private static void pull(CueKit k) {
        Vec3 ground = k.ground();
        MotionArt.gust(k, 0, ground, 0.2D, 1.0D, 0, 8, HIDE);
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), ground.add(0.0D, 0.05D, 0.0D), Vec3.UP, 40.0D, 4, 0.05D, 0.1D);
            k.sound("minecraft:item.shield.block", 0.3D, 1.5D);
        }
    }

    /** A bright ring on the shield face; each pet leaves a short streak as it leaps. */
    static void answeringPack(CueKit k) {
        if ("leap".equals(k.args().text("kind", "ring"))) {
            leap(k);
            return;
        }
        Vec3 face = TamingPairCues.level(k.heading());
        Vec3 rim = k.anchor();
        double strength = TamingPairCues.hold(k.age(), 5, 12);
        MotionArt.halo(k, 0, rim, face, 0.55D, 0.8D * strength, GLASS);
        MotionArt.impact(k, 1, rim, 0.45D, 0, 6, GOLD);
        if (k.at(0)) {
            k.ring(k.brush("minecraft:crit"), rim, 0.5D, 10, 0.1D, 0.0D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.1D);
        }
        if (k.at(3)) {
            k.sound("minecraft:entity.wolf.growl", 0.5D, 1.0D);
        }
    }

    private static void leap(CueKit k) {
        Vec3 flight = k.vector("direction", Vec3.UP);
        Vec3 toward = flight.lengthSquared() < 1.0E-6D ? Vec3.UP : flight.normalize();
        double drawn = Shells.ease((k.age() + 1.0D) / 3.0D);
        double fade = TamingPairCues.hold(k.age(), 4, 12);
        if (fade > 0.0D) {
            k.mesh(0, WorldMeshes.ribbon(STREAK, k.anchor(), new Vec3[]{Vec3.ZERO, toward.multiply(LEAP_STREAK_BLOCKS * 0.5D * drawn),
                            toward.multiply(LEAP_STREAK_BLOCKS * drawn)}, new double[]{0.05D, 0.05D, 0.02D})
                    .fades(0.0D, 0.8D, 1.0D).tint(HIDE).alpha(0.6D * fade));
        }
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), k.anchor(), toward.multiply(-1.0D), 25.0D, 3, 0.05D, 0.12D);
        }
    }
}
