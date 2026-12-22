package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Excavation mutation: Fault Line, Mole Strike and Earthen Mantle. */
final class KineticsPairCuesExcavation {
    static final int SETTLE = 10;
    static final int FAULT_TICKS = 16;
    static final int MOLE_TICKS = 14;
    static final int MANTLE_TICKS = 12;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final int MOUND_SLOTS = 16;
    private static final int CHIP_BASE = 40;

    private KineticsPairCuesExcavation() {
    }

    static void register(CueSet cues) {
        cues.timed("fault_line", FAULT_TICKS, KineticsPairCuesExcavation::faultLine);
        cues.timed("mole_strike", MOLE_TICKS, KineticsPairCuesExcavation::moleStrike);
        cues.cue("earthen_mantle", MANTLE_TICKS, KineticsPairCuesExcavation::earthenMantle);
    }

    /**
     * Fault Line. An orange impact flash and crack where the smash lands, then the fault runs out along the facing: each
     * block of it heaves up as a mound of the ground's own texture as the front passes and settles back, with crumbs
     * hopping off the front. One deep rooted-dirt grind as it starts.
     */
    static void faultLine(CueKit k) {
        Vec3 dir = level(k.vector("direction", null), k.heading());
        Vec3 side = CueKit.side(dir);
        Id block = k.id("block", DIRT);
        int length = Math.max(1, (int) Math.round(k.number("length", 6.0D)));
        double width = Math.max(1.0D, k.number("width", 3.0D));
        int run = Math.max(1, k.integer("ticks", FAULT_TICKS) - SETTLE);
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
        }
        MotionArt.impact(k, 0, ground.add(0.0D, 0.1D, 0.0D), 0.7D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
        MotionArt.crack(k, 1, ground, 0.9D, 0, run + SETTLE, SkillMaterial.KINETICS_IMPACT.packed());
        for (int i = 1; i <= Math.min(length, MOUND_SLOTS); i++) {
            int start = (int) Math.floor((double) i * run / length);
            double share = (k.age() - start) / 8.0D;
            if (share < 0.0D || share > 1.0D) {
                continue;
            }
            Vec3 at = ground.add(dir.multiply(i));
            Vec3 floor = k.groundAt(at.add(0.0D, 1.0D, 0.0D));
            Vec3 base = floor != null ? floor : at;
            double fade = 1.0D - share;
            TradeArt.heave(k, 2 + i, base, width * 0.35D, 0.45D, 0.4D * Math.sin(share * Math.PI),
                    fade * k.firstPersonFade(base), block);
            TradeArt.chipsOut(k, CHIP_BASE + i * 3, base.add(side.multiply(i % 2 == 0 ? 0.4D : -0.4D)).add(0.0D, 0.1D, 0.0D),
                    Vec3.UP, block, TradeArt.Chips.settle(3, 0.12D, 0.2D, base.y()), k.age() - start, SETTLE);
        }
    }

    /**
     * Mole Strike. Phase 0, the dive: a low soil furrow races over the surface from the player to the eruption, a small
     * mound of the ground's texture riding its front, with a muffled dirt grind. Phase 1, the eruption: an orange burst
     * at the ground, a ring of the ground's blocks heaving up and clods of it thrown high and falling back round the
     * spot, with the mace's heavy smash.
     */
    static void moleStrike(CueKit k) {
        Id block = k.id("block", DIRT);
        if (k.integer("phase", 0) == 1) {
            erupt(k, block);
            return;
        }
        Vec3 dir = level(k.vector("direction", null), k.heading());
        double length = Math.max(1.0D, k.number("length", 6.0D));
        int ticks = Math.max(1, k.integer("ticks", MOLE_TICKS));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.8D);
        }
        double run = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        Vec3 front = ground.add(dir.multiply(length * run));
        Vec3 floor = k.groundAt(front.add(0.0D, 1.0D, 0.0D));
        Vec3 base = floor != null ? floor : front;
        TradeArt.heave(k, 0, base, 0.35D, 0.3D, 0.18D, k.envelope(1, 4) * k.firstPersonFade(base), block);
        MotionArt.crack(k, 1, ground.add(dir.multiply(length * run * 0.5D)), Math.max(0.5D, length * run * 0.5D), 0, ticks,
                SkillMaterial.EXCAVATION_SOIL.packed());
        if (k.every(2)) {
            k.scatter(k.block(block), base.add(0.0D, 0.1D, 0.0D), 2, 0.2D, 0.05D);
        }
    }

    private static void erupt(CueKit k, Id block) {
        double radius = Math.max(1.0D, k.number("radius", 2.5D));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:item.mace.smash_ground_heavy", 1.0D, 0.9D);
        }
        MotionArt.impact(k, 0, ground.add(0.0D, 0.15D, 0.0D), 1.0D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
        double share = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        TradeArt.heave(k, 1, ground, 0.4D + share * radius, 0.6D, 0.45D * Math.sin(share * Math.PI),
                k.envelope(1, 6) * k.firstPersonFade(ground), block);
        TradeArt.chipsOut(k, 2, ground.add(0.0D, 0.2D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.clods((int) Math.round(8 * k.nearCamera(ground)), 0.45D, 35.0D, 0.15D, 0.25D, ground.y(),
                        ground.y()), k.age(), MOLE_TICKS);
    }

    /**
     * Earthen Mantle. An orange flash at the crater, then clods of the spent earth fly up out of it and settle round the
     * player's legs, more of them for a thicker mantle, with a gravel crunch. Thinned near the player's own camera.
     */
    static void earthenMantle(CueKit k) {
        Id block = k.id("block", DIRT);
        double points = Math.max(1.0D, k.number("points", 4.0D));
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.9D, 0.8D);
        }
        MotionArt.impact(k, 0, ground.add(0.0D, 0.1D, 0.0D), 0.6D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
        int clods = (int) Math.round(Math.min(8.0D, points) * k.nearCamera(ground.add(0.0D, 1.0D, 0.0D)));
        if (clods > 0) {
            TradeArt.chipsOut(k, 1, ground.add(0.0D, 0.1D, 0.0D), Vec3.UP, block,
                    TradeArt.Chips.settle(clods, 0.14D, 0.25D, ground.y()).size(0.12D, 0.18D), k.age(), MANTLE_TICKS);
        }
        TradeArt.heave(k, 20, ground, 0.5D, 0.3D, 0.1D * Math.sin(Math.min(1.0D, (k.age() + 1.0D) / 6.0D) * Math.PI),
                k.envelope(1, 5) * k.firstPersonFade(ground), block);
    }

    private static Vec3 level(Vec3 direction, Vec3 fallback) {
        Vec3 dir = direction == null ? fallback : direction;
        Vec3 flat = dir == null ? new Vec3(0.0D, 0.0D, 1.0D) : dir.withY(0.0D);
        return flat.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.normalize();
    }
}
