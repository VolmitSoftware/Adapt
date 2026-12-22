package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Chronos: Wound Clock's blood clock hand round a struck creature and its brass hold chime, Reprise's
 * brass thread from a cap kill and its closing ring of blood on a rewind, and Slow Blood's heavy slow drop. Blood is
 * the hunter's action, brass and sand the partner's result.
 */
final class HunterChronosCues {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int BONE = SkillMaterial.HUNTER_BONE.packed();
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final int SAND = SkillMaterial.CHRONOS_SAND.packed();
    private static final double TAU = Math.PI * 2.0D;
    static final int CLOCK_TICKS = 20;
    static final int REPRISE_TICKS = 14;
    static final int DROP_FALLBACK_TICKS = 30;
    private static final int THREAD_TRAVEL_TICKS = 10;
    private static final int RING_CLOSE_TICKS = 10;

    private HunterChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("wound_clock", CLOCK_TICKS, HunterChronosCues::woundClock);
        cues.cue("reprise", REPRISE_TICKS, HunterChronosCues::reprise);
        cues.timed("slow_blood", DROP_FALLBACK_TICKS, HunterChronosCues::slowBlood);
    }

    private static double in(int age, int ticks) {
        return Math.min(1.0D, (age + 1.0D) / ticks);
    }

    /** Phase 0: a blood clock hand sweeps one turn round the creature, thicker as its count nears the cap. Phase 1: a brass hold ring at the hunter's chest. */
    static void woundClock(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        if (k.integer("phase", 0) == 1) {
            holdRing(k);
            return;
        }
        Vec3 centre = k.anchor();
        double radius = k.number("radius", 0.6D);
        double fill = Math.min(1.0D, k.integer("stacks", 1) / (double) Math.max(1, k.integer("cap", 10)));
        double sweep = TAU * Shells.ease(in(k.age(), CLOCK_TICKS - 4));
        double alpha = 0.8D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), CLOCK_TICKS - 6, CLOCK_TICKS);
        if (alpha > 0.0D) {
            Vec3 tip = new Vec3(Math.cos(sweep) * radius, 0.0D, Math.sin(sweep) * radius);
            double width = 0.03D + 0.05D * fill;
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, centre, new Vec3[]{Vec3.ZERO, tip.multiply(0.6D), tip},
                    new double[]{width, width, 0.005D}).tint(BLOOD).alpha(alpha));
            k.mesh(1, WorldMeshes.arcBand(MeshArt.BAND, centre, radius, -0.02D, 0.02D, 0.0D, sweep).tint(BLOOD).alpha(alpha * 0.4D));
            k.mesh(2, WorldMeshes.disc(MeshArt.BAND, centre, 0.0D, 0.06D).tint(BRASS).alpha(alpha));
        }
        if (k.at(0) && k.flag("voice")) {
            k.sound("minecraft:block.lever.click", 0.35D, 1.6D);
        }
    }

    private static void holdRing(CueKit k) {
        int hold = Math.max(6, Math.min(CLOCK_TICKS, k.integer("ticks", CLOCK_TICKS)));
        double alpha = 0.7D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), hold - 6, hold);
        if (alpha > 0.0D) {
            double radius = 0.55D - 0.15D * in(k.age(), hold);
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, k.anchor(), radius, -0.03D, 0.03D).tint(BRASS).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 0.7D);
        }
    }

    /** Phase 0: a brass thread with a blood core runs from the corpse into the hunter. Phase 1: a blood ring closes on the hunter over a sand floor mark. */
    static void reprise(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            closingRing(k);
            return;
        }
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 from = k.anchor();
        Vec3 delta = k.vector("to", from).subtract(from);
        double reach = Shells.ease(in(k.age(), THREAD_TRAVEL_TICKS));
        double alpha = 0.85D * in(k.age(), 2) * HunterArt.fadeAfter(k.age(), THREAD_TRAVEL_TICKS, REPRISE_TICKS);
        if (alpha > 0.0D && delta.lengthSquared() > 1.0E-6D) {
            Vec3 head = delta.multiply(reach);
            Vec3 sag = head.multiply(0.5D).add(0.0D, -0.15D * reach, 0.0D);
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, from, new Vec3[]{Vec3.ZERO, sag, head},
                    new double[]{0.04D, 0.05D, 0.02D}).tint(BRASS).alpha(alpha));
            k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, from, new Vec3[]{Vec3.ZERO, sag, head},
                    new double[]{0.015D, 0.02D, 0.01D}).tint(BLOOD).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.2D);
        }
    }

    private static void closingRing(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 1.0D, 0.0D);
        Vec3 floor = k.anchor().add(0.0D, 0.03D, 0.0D);
        double close = Shells.ease(in(k.age(), RING_CLOSE_TICKS));
        double alpha = 0.8D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), RING_CLOSE_TICKS, REPRISE_TICKS);
        if (alpha > 0.0D) {
            double radius = 1.2D - 0.9D * close;
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, chest, radius, -0.06D, 0.06D).tint(BLOOD).alpha(alpha * k.nearCamera(chest)));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, chest, radius + 0.08D, -0.02D, 0.02D).tint(BONE).alpha(alpha * 0.5D * k.nearCamera(chest)));
            k.mesh(2, WorldMeshes.disc(MeshArt.BAND, floor, 0.0D, 0.5D + 0.4D * (1.0D - close)).tint(SAND).alpha(alpha * 0.5D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.warden.heartbeat", 0.8D, 1.2D);
        }
    }

    /** One large drop of blood leaves the wound and falls slowly to the ground, then spreads as a stain. */
    static void slowBlood(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        int total = Math.max(8, k.integer("ticks", DROP_FALLBACK_TICKS));
        double fall = Math.max(0.2D, k.number("fall", 1.0D));
        int landAt = total - 8;
        Vec3 top = k.anchor();
        double drop = fall * Shells.ease(in(k.age(), landAt));
        double alpha = 0.9D * in(k.age(), 3);
        if (k.age() < landAt) {
            Vec3 bead = top.add(0.0D, -drop, 0.0D);
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, bead, 0.09D).tint(BLOOD).alpha(alpha));
            WorldMeshes.Mesh tail = HunterArt.drop(bead.add(0.0D, 0.2D, 0.0D), bead, 0.08D, BLOOD, alpha * 0.6D);
            if (tail != null) {
                k.mesh(1, tail);
            }
        } else {
            double spread = in(k.age() - landAt, 4);
            k.mesh(2, HunterArt.spot(top.add(0.0D, -fall + 0.02D, 0.0D), 0.08D + 0.12D * spread, BLOOD,
                    0.7D * HunterArt.fadeAfter(k.age(), landAt + 2, total)));
        }
    }
}
