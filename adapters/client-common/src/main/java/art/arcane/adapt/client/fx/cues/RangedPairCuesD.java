package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's cues for the abilities of the Chronos pair. */
final class RangedPairCuesD {
    private static final int ECHO_TICKS = 14;
    private static final int VOLLEY_TICKS = 16;
    private static final int CLOCKSTOP_TICKS = 20;
    private static final int PHASE_OPEN = 0;
    private static final int PHASE_RELEASE = 2;
    private static final int SAND = SkillMaterial.CHRONOS_SAND.packed();
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final double ECHO_REACH = 6.0D;
    private static final int MAX_STACKS = 3;

    private RangedPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("replayed_shot", ECHO_TICKS, RangedPairCuesD::replayedShot);
        cues.cue("stopped_volley", VOLLEY_TICKS, RangedPairCuesD::stoppedVolley);
        cues.cue("clockstop_arrows", CLOCKSTOP_TICKS, RangedPairCuesD::clockstopArrows);
    }

    /**
     * Replayed Shot: a pale tick as the echo leaves the bow and a ghost arrow trail of end-rod dust and sand laid ahead of
     * it along its flight.
     */
    static void replayedShot(CueKit k) {
        Vec3 along = GearMeshes.unit(k.vector("velocity", k.look()), k.look());
        Vec3 from = k.anchor();
        if (k.at(0)) {
            k.line(k.brush("minecraft:end_rod"), from, from.add(along.multiply(ECHO_REACH)), 10, along.multiply(0.02D));
            k.scatter(k.dust(SkillMaterial.CHRONOS_SAND, 0.7F), from, 4, 0.1D, 0.02D);
            k.sound("minecraft:block.comparator.click", 0.4D, 1.7D);
        }
        GearMeshes.streak(k, 0, GearMeshes.STRAND, SAND, from, from.add(along.multiply(ECHO_REACH)), 0.06D, 0,
                ECHO_TICKS - 2);
    }

    /**
     * Stopped Volley: opening, a small brass clock face stands beside the archer and ticks low; each held arrow shimmers
     * with end-rod dust and a tick; the release is a rush along the loosed line with the pitched-up sonic charge.
     */
    static void stoppedVolley(CueKit k) {
        int phase = k.integer("phase", PHASE_OPEN);
        Vec3 along = GearMeshes.unit(k.vector("direction", k.look()), k.look());
        Vec3 at = k.anchor();
        if (phase == PHASE_OPEN) {
            if (k.at(0)) {
                k.sound("minecraft:block.comparator.click", 0.5D, 0.6D);
                k.scatter(k.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), at, 6, 0.3D, 0.01D);
            }
            Vec3 side = CueKit.side(CueKit.flat(along).normalize());
            GearMeshes.clock(k, 0, BRASS, at.add(side.multiply(0.6D)), side, 0.35D, k.progress() * Math.PI, 0.6D * GearMeshes.life(k, 3, 6));
            return;
        }
        if (phase == PHASE_RELEASE) {
            if (k.at(0)) {
                k.sound("minecraft:entity.warden.sonic_charge", 0.25D, 1.9D);
                k.sound("minecraft:entity.phantom.flap", 0.5D, 1.9D);
                k.cone(k.brush("minecraft:end_rod"), at, along, 25.0D, 8, 0.2D, 0.6D);
            }
            GearMeshes.streak(k, 0, GearMeshes.STRAND, SAND, at, at.add(along.multiply(ECHO_REACH)), 0.08D, 0, VOLLEY_TICKS - 4);
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.comparator.click", 0.3D, 1.5D);
            k.scatter(k.brush("minecraft:end_rod"), at, 3, 0.12D, 0.005D);
        }
        GearMeshes.glint(k, 0, SAND, at, 0.25D, 0, VOLLEY_TICKS - 4);
    }

    /**
     * Clockstop Arrows: one ring of end-rod dust turns round the creature for every stack, and the third stack stops it
     * under a brass clock face over its head with a single low tick.
     */
    static void clockstopArrows(CueKit k) {
        int stacks = Math.max(1, Math.min(MAX_STACKS, k.integer("stacks", 1)));
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 mid = k.anchor();
        if (k.at(0)) {
            for (int ring = 0; ring < stacks; ring++) {
                k.ring(k.brush("minecraft:end_rod"), mid.add(0.0D, (ring - 1) * height * 0.25D, 0.0D), 0.5D + 0.1D * ring, 12, 0.0D, 0.02D);
            }
            k.sound("minecraft:block.comparator.click", 0.3D, 1.2D + 0.2D * stacks);
        }
        if (k.flag("stop")) {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.bell", 0.3D, 0.5D);
            }
            Vec3 above = mid.add(0.0D, height * 0.5D + 0.5D, 0.0D);
            GearMeshes.clock(k, 0, BRASS, above, Vec3.UP, 0.4D, k.progress() * 0.4D, 0.7D * GearMeshes.life(k, 4, 6));
        }
    }
}
