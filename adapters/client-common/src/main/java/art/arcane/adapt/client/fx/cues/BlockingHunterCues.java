package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Hunter: the red pulse a blocked hit sends up the shield arm, and the footprint trail a blocked shot
 * lays from you to its shooter. The shield's glass carries the action, the hunter's blood the result.
 */
final class BlockingHunterCues {
    static final int PULSE_TICKS = 14;
    static final int TRAIL_TICKS = 20;
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final int RUN_TICKS = 8;
    private static final int BEADS = 3;
    private static final int MAX_PRINTS = 12;
    private static final double PRINT_SPACING = 0.9D;
    private static final int REVEAL_TICKS = 10;

    private BlockingHunterCues() {
    }

    static void register(CueSet cues) {
        cues.cue("instinct_pulse", PULSE_TICKS, BlockingHunterCues::instinctPulse);
        cues.cue("quarry_mark", TRAIL_TICKS, BlockingHunterCues::quarryMark);
    }

    /**
     * Guarded Instinct. A ring flares on the shield face, then three beads of blood run from it up the arm to the
     * shoulder, each a beat behind the last and fading at the top, under one very quiet roar.
     */
    static void instinctPulse(CueKit k) {
        Vec3 facing = CueKit.flat(k.vector("direction", null));
        facing = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : k.heading();
        Vec3 hand = BlockingCues.guardPoint(k, facing);
        if (k.at(0)) {
            k.sound("minecraft:entity.ravager.roar", 0.15D, 1.6D);
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), hand, 4, 0.15D, 0.02D);
        }
        double share = GearMeshes.window(k, 0, 6);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, GLASS, hand, facing, 0.08D + 0.18D * share, 0.2D + 0.25D * share, 0.0D,
                GearMeshes.flare(share));
        Vec3 shoulder = k.at(0.0D, 0.45D, 0.0D).add(CueKit.side(facing).multiply(k.firstPersonActor() ? 0.0D : 0.3D));
        double own = k.firstPersonActor() ? 0.4D : 1.0D;
        for (int bead = 0; bead < BEADS; bead++) {
            double run = (k.age() - bead * 2) / (double) RUN_TICKS;
            if (run < 0.0D || run > 1.0D) {
                continue;
            }
            Vec3 at = hand.add(shoulder.subtract(hand).multiply(run));
            double size = 0.07D * (1.0D - 0.5D * run) * own;
            k.mesh(1 + bead, WorldMeshes.box(at, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(size, size, size), Quat.IDENTITY))
                    .tint(BLOOD).alpha(0.9D * (1.0D - run * run)));
        }
    }

    /**
     * Quarry Mark, for the marked player's owner only. Boot prints in blood lead across the ground from your feet toward
     * the shooter, each shown a beat after the last, then all fade; a soft chime sounds once.
     */
    static void quarryMark(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.hit_player", 0.35D, 0.6D);
        }
        Vec3 dir = CueKit.flat(k.vector("direction", null));
        if (dir.lengthSquared() < 1.0E-6D) {
            return;
        }
        dir = dir.normalize();
        Vec3 side = CueKit.side(dir);
        int prints = (int) Math.max(1.0D, Math.min(MAX_PRINTS, k.number("distance", 6.0D) / PRINT_SPACING));
        Quat yaw = Quat.axisAngle(0F, 1F, 0F, (float) Math.atan2(dir.x(), dir.z()));
        double fade = k.envelope(2, 6);
        Vec3 ground = k.ground();
        for (int i = 0; i < prints; i++) {
            if (k.age() < i * REVEAL_TICKS / (double) prints) {
                continue;
            }
            double lateral = (i % 2 == 0 ? 1.0D : -1.0D) * 0.12D;
            Vec3 at = ground.add(dir.multiply(PRINT_SPACING * (i + 1))).add(side.multiply(lateral));
            Vec3 floor = k.groundAt(at.add(0.0D, 1.0D, 0.0D));
            Vec3 base = (floor != null ? floor : at).add(0.0D, 0.02D, 0.0D);
            double alpha = 0.85D * fade * k.firstPersonFade(base);
            k.mesh(2 * i, WorldMeshes.box(base, new Transform(Vec3.ZERO, yaw, new Vec3(0.1D, 0.015D, 0.17D), Quat.IDENTITY))
                    .tint(BLOOD).alpha(alpha));
            k.mesh(2 * i + 1, WorldMeshes.box(base.subtract(dir.multiply(0.15D)), new Transform(Vec3.ZERO, yaw,
                    new Vec3(0.07D, 0.015D, 0.07D), Quat.IDENTITY)).tint(BLOOD).alpha(alpha));
        }
    }
}
