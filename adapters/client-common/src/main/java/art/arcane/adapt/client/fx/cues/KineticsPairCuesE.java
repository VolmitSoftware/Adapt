package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Blocking mutation: Landing Guard, Shielded Charge and Phalanx Jab. */
final class KineticsPairCuesE {
    static final int GUARD_TICKS = 8;
    static final int CHARGE_TICKS = 8;
    static final int JAB_TICKS = 6;
    private static final Id STONE = Id.minecraft("stone");
    private static final double RIM = 0.06D;

    private KineticsPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.timed("landing_guard", GUARD_TICKS, KineticsPairCuesE::landingGuard);
        cues.cue("shielded_charge", CHARGE_TICKS, KineticsPairCuesE::shieldedCharge);
        cues.cue("phalanx_jab", JAB_TICKS, KineticsPairCuesE::phalanxJab);
    }

    /**
     * Landing Guard. Phase 0 on the smasher for the guard window: an orange crack and a white pressure ring run out from
     * the landing, then the blue-glass ward face with its slate rim holds on the off-hand shield, following the player's
     * front, fading in over 3 ticks and out over the last 5. Phase 1 on each blocked hit: the ward flashes toward the
     * attacker and glass chips drop off it, with the vanilla shield block.
     */
    static void landingGuard(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            guardFlash(k, true);
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 5.0D));
        if (k.during(0, 8)) {
            MotionArt.crack(k, 0, k.ground(), 1.2D, 0, 8, SkillMaterial.KINETICS_IMPACT.packed());
            Looks.wave(k, 1, k.ground().add(0.0D, 0.05D, 0.0D), 0.4D, radius, 0, 6, 3, SkillMaterial.KINETICS_AIR.packed());
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.5D, 0.9D);
        }
        Vec3 facing = BlockingCues.unitLevel(k.look(), k.heading());
        Vec3 point = BlockingCues.guardPoint(k, facing);
        double strength = GearMeshes.life(k, 3, 5) * k.firstPersonFade(point);
        GearMeshes.face(k, 2, GearMeshes.WARD, BlockingCues.GLASS, point, facing, 0.0D, BlockingCues.FACE_RADIUS, 0.0D,
                0.45D * strength);
        k.mesh(3, WorldMeshes.disc(BlockingCues.EDGE_RING, point.add(facing.multiply(0.01D)), BlockingCues.FACE_RADIUS,
                BlockingCues.FACE_RADIUS + RIM).axis(facing).segments(32).tint(BlockingCues.SLATE).alpha(0.8D * strength));
    }

    /**
     * Shielded Charge. Phase 0 on the runner as a shot is sent back: steel sparks fly off the shield face ahead and the
     * ward flashes for 4 ticks, with the shield block. Phase 1 at the knocked down creature's feet: a white push ring
     * runs out along the ground, the floor block's crumbs and slate chips kick up, with a low anvil thud.
     */
    static void shieldedCharge(CueKit k) {
        Vec3 facing = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        if (k.integer("phase", 0) == 0) {
            Vec3 point = BlockingCues.guardPoint(k, facing);
            if (k.at(0)) {
                k.cone(k.brush("steel_spark"), point, facing.add(0.0D, 0.2D, 0.0D), 40.0D, 8, 0.15D, 0.3D);
                k.sound("minecraft:item.shield.block", 0.8D, 1.3D);
            }
            if (k.during(0, 4)) {
                GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, point, facing, 0.0D, BlockingCues.FACE_RADIUS,
                        0.0D, 0.6D * (1.0D - k.age() / 4.0D) * k.firstPersonFade(point));
            }
            return;
        }
        MotionArt.gust(k, 0, k.ground(), 0.2D, 1.0D, 0, CHARGE_TICKS, SkillMaterial.KINETICS_AIR.packed());
        if (k.at(0)) {
            Vec3 floor = k.ground().add(0.0D, 0.1D, 0.0D);
            k.scatter(k.block(k.id("block", STONE)), floor, 8, 0.4D, 0.1D);
            k.cone(k.brush("rock_chip").tint(SkillMaterial.BLOCKING_SLATE), floor, facing.add(0.0D, 0.6D, 0.0D), 50.0D, 4,
                    0.1D, 0.2D);
            k.sound("minecraft:block.anvil.land", 0.4D, 0.8D);
        }
    }

    /**
     * Phalanx Jab. Phase 0 at the jabbed creature: a short white thrust shoots from the spear hand past the shield rim
     * to the contact point and white dust puffs where it lands, with a wood knock and a soft swish. Phase 1 on the
     * stance holder for each blocked hit: the ward flashes toward the attacker and glass chips drop; the shield block
     * sound comes from the block itself.
     */
    static void phalanxJab(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            guardFlash(k, false);
            return;
        }
        Vec3 from = k.anchor().add(k.vector("from", Vec3.ZERO));
        Vec3 span = k.anchor().subtract(from);
        Vec3 past = span.lengthSquared() > 1.0E-6D ? k.anchor().add(span.normalize().multiply(0.2D)) : k.anchor();
        MotionArt.thrust(k, 0, from, past, 0.05D, 0, 4, SkillMaterial.KINETICS_AIR.packed());
        if (k.at(1)) {
            k.scatter(k.dust(SkillMaterial.KINETICS_AIR, 0.6F), k.anchor(), 4, 0.1D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.hit", 0.6D, 1.1D);
            k.sound("minecraft:entity.player.attack.sweep", 0.35D, 1.5D);
        }
    }

    /** The ward on the off-hand shield flashes toward the hit for 4 ticks and a few glass chips fall off it. */
    private static void guardFlash(CueKit k, boolean voiced) {
        Vec3 facing = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 point = BlockingCues.guardPoint(k, facing);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F), point, 4, 0.15D, 0.04D);
            if (voiced) {
                k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
            }
        }
        if (k.during(0, 4)) {
            GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, point, facing, 0.0D, BlockingCues.FACE_RADIUS, 0.0D,
                    0.7D * (1.0D - k.age() / 4.0D) * k.firstPersonFade(point));
        }
    }
}
