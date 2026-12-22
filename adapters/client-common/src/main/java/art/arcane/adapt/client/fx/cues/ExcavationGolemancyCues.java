package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Golemancy: the soil a golem's arm throws as it works the staked plan, the arc a slammed creature
 * flies to the guardian, and the clay golem that heaves up beside the digger and crumbles again. Soil carries the action,
 * copper and the turquoise rune show the golem.
 */
final class ExcavationGolemancyCues {
    static final int CREW_TICKS = 12;
    static final int PITCH_TICKS = 40;
    static final int PITCH_MAX_FLIGHT = 30;
    static final int STRIKE_TICKS = 10;
    static final int SENTINEL_TICKS = 22;
    static final int RISE_END = 12;
    static final int CRUMBLE_TICKS = 18;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id CLAY = Id.minecraft("clay");
    private static final double ARM_HEIGHT = 1.5D;
    private static final double ARM_REACH = 1.1D;
    private static final double ARC_LIFT = 1.4D;
    private static final int ARC_TAIL = 4;
    private static final double GOLEM_TALL = 2.7D;

    private ExcavationGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("earthwork_crew", CREW_TICKS, ExcavationGolemancyCues::earthworkCrew);
        cues.cue("pitch_to_the_guard", PITCH_TICKS, ExcavationGolemancyCues::pitchToTheGuard);
        cues.cue("clay_sentinel", SENTINEL_TICKS, ExcavationGolemancyCues::claySentinel);
    }

    /**
     * Earthwork Crew, anchored on the golem's feet. A handoff (flag {@code assign}): a ring of soil heaves up round the golem
     * and a turquoise rune glint opens over its chest, with the repair clank. A dig: the arm throws a few chips of the cut
     * ground toward the cell it is working, a copper rivet flashing at the elbow, under a short root-and-soil break.
     */
    static void earthworkCrew(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 ground = k.ground();
        if (k.flag("assign")) {
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.repair", 0.7D, 1.1D);
            }
            TradeArt.heaveRun(k, 0, ground, 0.6D, 1.3D, 0.2D, 0, 9, block);
            GearMeshes.glint(k, 1, SkillMaterial.GOLEMANCY_RUNE.packed(), ground.add(0.0D, 1.6D, 0.0D), 0.25D, 2, 8);
            return;
        }
        Vec3 direction = k.vector("direction", Vec3.UP);
        Vec3 level = new Vec3(direction.x(), 0.0D, direction.z());
        Vec3 ahead = level.lengthSquared() < 1.0E-6D ? Vec3.ZERO : level.normalize();
        int blocks = Math.max(1, Math.min(8, k.integer("blocks", 1)));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.9D);
        }
        Vec3 hand = ground.add(ahead.multiply(ARM_REACH)).add(0.0D, ARM_HEIGHT, 0.0D);
        TradeArt.chipsOut(k, 0, hand, ahead.add(0.0D, 0.4D, 0.0D), block,
                TradeArt.Chips.settle(2 + blocks, 0.12D, 0.16D, ground.y()).size(0.07D, 0.12D), k.age(), CREW_TICKS);
        GearMeshes.glint(k, 8, SkillMaterial.GOLEMANCY_COPPER.packed(), hand.add(ahead.multiply(-0.4D)), 0.14D, 0, 4);
    }

    /**
     * Pitch to the Guard, anchored on the slammed creature's feet. The throw (arg {@code to} the guardian): soil chips ride a
     * high arc from the creature to the golem, three or four behind the head, and a turquoise glint opens over the golem as
     * they near it. The strike (flag {@code strike}): a crack opens under the creature and soil bursts off it, under the
     * iron golem's blow.
     */
    static void pitchToTheGuard(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 ground = k.ground();
        if (k.flag("strike")) {
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.attack", 0.9D, 1.0D);
            }
            TradeArt.fracture(k, 0, ground, 0.8D, k.envelope(1, 6));
            TradeArt.chipsOut(k, 1, ground.add(0.0D, 0.2D, 0.0D), Vec3.UP, block,
                    TradeArt.Chips.settle(6, 0.14D, 0.2D, ground.y()), k.age(), STRIKE_TICKS);
            return;
        }
        Vec3 to = k.vector("to", ground.add(0.0D, 0.0D, 4.0D));
        int flight = Math.max(4, Math.min(PITCH_MAX_FLIGHT, k.integer("ticks", 20)));
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.7D, 0.7D);
        }
        Vec3 from = ground.add(0.0D, 0.3D, 0.0D);
        Vec3 target = new Vec3(to.x(), ground.y() + 1.6D, to.z());
        CueKit.Brush brush = k.block(block);
        for (int tail = 0; tail < ARC_TAIL; tail++) {
            double share = Math.min(1.0D, Math.max(0.0D, (k.age() - tail) / (double) flight));
            if (k.age() - tail < 0 || share >= 1.0D) {
                continue;
            }
            Vec3 at = from.add(target.subtract(from).multiply(share)).add(0.0D, Math.sin(share * Math.PI) * ARC_LIFT, 0.0D);
            k.point(brush, at, new Vec3(0.0D, -0.02D, 0.0D));
        }
        if (k.age() >= flight - 3) {
            GearMeshes.glint(k, 2, SkillMaterial.GOLEMANCY_RUNE.packed(), target.add(0.0D, 0.9D, 0.0D), 0.25D, flight - 3, 6);
        }
    }

    /**
     * Clay Sentinel, anchored on the golem's feet. The rise: the ground heaves in a ring and a body of clay climbs the
     * golem's height in three blocks, legs, chest and head, then lets go as the golem stands, with a wet muddy break. The
     * crumble (flag {@code crumble}): clay chips fall off the whole height and a ring of soil settles, under the same sound
     * going down.
     */
    static void claySentinel(CueKit k) {
        Id block = k.id("block", CLAY);
        Vec3 ground = k.ground();
        int tint = SkillMaterial.EXCAVATION_SOIL.packed();
        if (k.flag("crumble")) {
            if (k.at(0)) {
                k.sound("minecraft:block.mud.break", 0.8D, 0.7D);
            }
            for (int part = 0; part < 3; part++) {
                TradeArt.chipsOut(k, part, ground.add(0.0D, 0.5D + (part * 0.8D), 0.0D), null, block,
                        TradeArt.Chips.settle(4, 0.06D, 0.04D, ground.y()).size(0.08D, 0.14D), k.age(), CRUMBLE_TICKS);
            }
            TradeArt.heaveRun(k, 4, ground, 0.4D, 1.1D, 0.12D, 0, 10, block);
            return;
        }
        int rise = Math.max(4, Math.min(RISE_END, k.integer("ticks", RISE_END)));
        if (k.at(0)) {
            k.sound("minecraft:block.mud.break", 0.8D, 0.8D);
        }
        TradeArt.heaveRun(k, 0, ground, 0.3D, 1.2D, 0.3D, 0, rise, block);
        double share = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / rise));
        double fade = k.age() <= rise ? 1.0D : Math.max(0.0D, (rise + 5 - k.age()) / 5.0D);
        if (fade > 0.0D) {
            double[] heights = {GOLEM_TALL * 0.35D, GOLEM_TALL * 0.4D, GOLEM_TALL * 0.2D};
            double[] widths = {0.9D, 1.5D, 0.7D};
            double base = 0.0D;
            for (int part = 0; part < heights.length; part++) {
                double high = heights[part] * share;
                Vec3 center = ground.add(0.0D, base + (high * 0.5D), 0.0D);
                k.mesh(10 + part, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY,
                        new Vec3(widths[part], high, 0.9D), Quat.IDENTITY)).tint(tint).alpha(0.85D * fade));
                base += heights[part] * share;
            }
        }
        GearMeshes.glint(k, 14, SkillMaterial.GOLEMANCY_RUNE.packed(), ground.add(0.0D, GOLEM_TALL * 0.55D, 0.0D), 0.25D, rise, 6);
    }
}
