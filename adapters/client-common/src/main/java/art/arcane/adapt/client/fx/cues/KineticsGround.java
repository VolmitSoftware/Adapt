package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Marks Kinetics leaves on the ground: boot scuffs dragged in the ground block's own texture and flat pressure rings. */
final class KineticsGround {
    /** The ground texture darkened 30 percent, so a scuff reads as churned ground. */
    static final int SCUFF_SHADE = 0xB3B3B3;
    /** Half the gap between the two heels. */
    static final double HEEL_GAP = 0.12D;
    private static final Id RIPPLE = MeshArt.RIPPLE;

    private KineticsGround() {
    }

    /** The level unit of {@code given}, else {@code fallback}. */
    static Vec3 level(Vec3 given, Vec3 fallback) {
        Vec3 flat = given == null ? Vec3.ZERO : CueKit.flat(given);
        return flat.lengthSquared() > 1.0E-6D ? flat.normalize() : fallback;
    }

    /** One flat scuff of {@code block}'s texture lying on the ground from {@code start}, {@code length} along {@code along}. */
    static void scuff(CueKit k, int slot, Vec3 start, Vec3 along, double length, double width, Id block, double alpha) {
        if (length < 0.02D || alpha <= 0.0D) {
            return;
        }
        double half = width * 0.5D;
        k.mesh(slot, WorldMeshes.card(TradeArt.blockTexture(block), start, new double[]{half, half}, new double[]{length, 0.0D})
                .axis(along).across(CueKit.side(along)).tint(SCUFF_SHADE).alpha(alpha));
    }

    /** Two scuffs, one from each heel either side of {@code floor}, running {@code length} along {@code along}. Slots slot, slot+1. */
    static void heels(CueKit k, int slot, Vec3 floor, Vec3 along, double length, double width, Id block, double alpha) {
        Vec3 side = CueKit.side(along);
        for (int heel = 0; heel < 2; heel++) {
            Vec3 start = floor.add(side.multiply(heel == 0 ? HEEL_GAP : -HEEL_GAP));
            scuff(k, slot + heel, start, along, length, width, block, alpha);
        }
    }

    /** A flat ripple ring lying at {@code floor}, {@code outer} blocks out and {@code width} deep, tinted {@code tint}. */
    static void ring(CueKit k, int slot, Vec3 floor, double outer, double width, int tint, double alpha) {
        if (outer <= 0.02D || alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.disc(RIPPLE, floor, Math.max(0.0D, outer - width), outer).segments(32).tint(tint).alpha(alpha));
    }

    /** 1 up to {@code from}, then falling evenly to 0 at {@code to}. */
    static double fading(CueKit k, int from, int to) {
        if (k.age() < from) {
            return 1.0D;
        }
        return Math.max(0.0D, 1.0D - (double) (k.age() - from) / Math.max(1, to - from));
    }
}
