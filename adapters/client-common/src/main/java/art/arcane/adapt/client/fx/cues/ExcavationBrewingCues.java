package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Brewing: Laced Slam's earth line wet with the potion and the strip that steams after it, Steeped
 * Spoil's mote rising off a dug block, and Vitriol's brew dripping off the blade and the rock slumping into coloured
 * smoke. Soil and stone carry the action, the potion's own colour the result.
 */
final class ExcavationBrewingCues {
    static final int SLAM_TICKS = 16;
    static final int STRIP_TICKS = 20;
    static final int MOTE_TICKS = 14;
    static final int COAT_TICKS = 1200;
    static final int SLUMP_TICKS = 12;
    private static final double LINE_STEP = 1.5D;
    private static final int MAX_LENGTH = 24;

    private ExcavationBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.timed("laced_slam", STRIP_TICKS, ExcavationBrewingCues::lacedSlam);
        cues.cue("steeped_spoil", MOTE_TICKS, ExcavationBrewingCues::steepedSpoil);
        cues.timed("vitriol", COAT_TICKS, ExcavationBrewingCues::vitriol);
    }

    /**
     * Laced Slam. At impact a splat of the potion lies on the ground every step of the line and beads jump off it, under
     * the splash break. Each strip second the same line holds a faint wet sheen with a bead of vapour rising per step.
     */
    static void lacedSlam(CueKit k) {
        int tint = k.color("tint", SkillMaterial.BREWING_GLASS).packed();
        Vec3 heading = k.vector("direction", Vec3.ZERO);
        if (heading.lengthSquared() < 1.0E-6D) {
            heading = k.heading();
        }
        int length = Math.max(1, Math.min(MAX_LENGTH, k.integer("length", 6)));
        double half = Math.max(0.5D, Math.min(3.0D, k.number("half", 1.25D)));
        boolean strip = k.flag("strip");
        int steps = (int) Math.max(1L, Math.round(length / LINE_STEP));
        double fade = k.envelope(3, 6);
        double wet = strip ? 0.25D : 0.4D + 0.08D * Math.min(5, Math.max(0, k.integer("hits", 0)));
        if (!strip && k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.7D, 0.9D);
        }
        for (int index = 0; index < steps; index++) {
            Vec3 point = k.anchor().add(heading.multiply((index + 0.5D) * LINE_STEP));
            double floor = BrewDrops.floorY(k, point);
            Vec3 rest = new Vec3(point.x(), floor + 0.02D, point.z());
            double size = strip ? half * 0.6D : half * (0.5D + 0.4D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D)));
            k.mesh(index, WorldMeshes.disc(GearMeshes.SPLAT, rest, 0.0D, size).segments(16).turn(GearMeshes.lay(rest))
                    .tint(tint).alpha(wet * fade));
            if (strip) {
                double rise = (k.age() + index * 3.0D) % STRIP_TICKS / (double) STRIP_TICKS;
                k.mesh(steps + index, WorldMeshes.sphere(GearMeshes.VEIL, rest.add(0.0D, 0.2D + rise * 0.9D, 0.0D), 0.12D, 6,
                        0.0D, 1.0D).tint(tint).alpha(0.4D * (1.0D - rise) * fade));
            } else {
                Vec3 jump = new Vec3(0.04D * ((index % 3) - 1), 0.18D, 0.04D * ((index % 2) * 2 - 1));
                BrewDrops.fling(k, steps + index, tint, rest.add(0.0D, 0.1D, 0.0D), jump, 0.05D, 0.12D, 0, floor, 6, 0.8D);
            }
        }
    }

    /** Steeped Spoil. A faint mote of the potion's colour rises off the dug block and thins away. */
    static void steepedSpoil(CueKit k) {
        int tint = k.color("tint", SkillMaterial.BREWING_GLASS).packed();
        double t = (k.age() + 1.0D) / MOTE_TICKS;
        if (k.flag("onset") && k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.35D, 1.4D);
        }
        Vec3 at = k.anchor().add(0.0D, 0.3D + 0.8D * t, 0.0D);
        k.mesh(0, WorldMeshes.sphere(GearMeshes.VEIL, at, 0.08D + 0.04D * t, 6, 0.0D, 1.0D).tint(tint)
                .alpha(0.5D * k.envelope(3, 6)));
    }

    /**
     * Vitriol. On the shovel: beads of the brew gather on the blade and drip off every few ticks for the window. On a
     * dissolved block: the rock's own colour slumps down as a shrinking lump while coloured smoke lifts off it, with a
     * hiss.
     */
    static void vitriol(CueKit k) {
        int tint = k.color("tint", SkillMaterial.BREWING_GLASS).packed();
        if (k.flag("dissolve")) {
            slump(k, tint);
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.4D, 1.2D);
        }
        Vec3 blade = k.at(0.0D, 0.85D, 0.0D).add(BrewDrops.hand(k, true).multiply(0.4D)).add(k.heading().multiply(0.45D));
        int cycle = k.age() % 8;
        k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, blade, 0.03D + 0.005D * cycle, 6, 0.0D, 1.0D).tint(tint)
                .alpha(0.8D * k.envelope(3, 5)));
        BrewDrops.fling(k, 1 + (k.age() / 8) % 3, tint, blade, Vec3.ZERO, 0.04D, 0.1D, k.age() - cycle,
                BrewDrops.floorY(k, blade), 6, 0.8D);
    }

    private static void slump(CueKit k, int tint) {
        double t = Math.min(1.0D, (k.age() + 1.0D) / SLUMP_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.25D, 1.6D);
        }
        double size = 0.45D * (1.0D - 0.8D * Shells.ease(t));
        Vec3 centre = k.anchor().add(0.0D, -0.5D + size, 0.0D);
        k.mesh(0, WorldMeshes.sphere(GearMeshes.VEIL, centre, size, 8, 0.0D, 1.0D)
                .tint(ExcavationArt.mix(SkillMaterial.EXCAVATION_FLINT.packed(), tint, t)).alpha(0.7D * (1.0D - t)));
        for (int index = 0; index < 3; index++) {
            Vec3 puff = k.anchor().add(0.15D * (index - 1), 0.2D + 0.6D * t + 0.1D * index, 0.1D * ((index % 2) * 2 - 1));
            k.mesh(1 + index, WorldMeshes.sphere(GearMeshes.VEIL, puff, 0.1D + 0.08D * t, 6, 0.0D, 1.0D).tint(tint)
                    .alpha(0.35D * k.envelope(3, 6)));
        }
    }
}
