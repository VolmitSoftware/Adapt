package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Excavation: Earthswim's dive and eruption, and Rolling Loam's ridge. */
final class AgilityPairCuesExcavation {
    static final int SWIM_TICKS = 16;
    static final int RIDGE_TICKS = 8;
    private static final int RIPPLE_TICKS = 14;
    private static final Id DIRT = Id.minecraft("dirt");

    private AgilityPairCuesExcavation() {
    }

    static void register(CueSet cues) {
        cues.cue("earthswim", SWIM_TICKS, AgilityPairCuesExcavation::earthswim);
        cues.cue("rolling_loam", RIDGE_TICKS, AgilityPairCuesExcavation::rollingLoam);
    }

    /**
     * The dive throws a plume of the ground's own dust, a ripple of that ground rolls under the surface to the exit,
     * and the exit erupts in a fountain of clods and a low ring.
     */
    static void earthswim(CueKit k) {
        Id block = k.id("block", DIRT);
        if (k.flag("erupt")) {
            eruption(k, block);
            return;
        }
        Vec3 path = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        if (k.at(0)) {
            k.cone(CueMotifs.ground(k, "block", "dirt_clod"), k.ground().add(0.0D, 0.1D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D), 40.0D,
                    k.count(12), 0.08D, 0.22D);
            MotionArt.impact(k, 1, k.ground().add(0.0D, 0.1D, 0.0D), 0.9D, 0, 6, SkillMaterial.AGILITY_AIR.packed());
            k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
        }
        if (k.age() <= RIPPLE_TICKS) {
            double t = (double) k.age() / RIPPLE_TICKS;
            Vec3 at = k.groundAt(k.anchor().add(path.multiply(t)));
            double r = 0.5D + 0.25D * Math.sin(k.age() * 1.1D);
            k.mesh(0, WorldMeshes.disc(TradeArt.blockTexture(block), at.add(0.0D, 0.04D, 0.0D), r - 0.12D, r).tint(0xFFFFFF)
                    .alpha(0.7D * AgilityArt.fade(k.age(), 8, RIPPLE_TICKS + 1)));
            if (k.every(2)) {
                k.point(CueMotifs.ground(k, "block", "dirt_clod"), at.add(0.0D, 0.15D, 0.0D), new Vec3(0.0D, 0.05D, 0.0D));
            }
        }
    }

    private static void eruption(CueKit k, Id block) {
        double radius = k.number("radius", 2.5D);
        Vec3 ground = k.ground();
        double t = Math.min(1.0D, k.age() / 8.0D);
        k.mesh(0, WorldMeshes.disc(TradeArt.blockTexture(block), ground.add(0.0D, 0.05D, 0.0D), radius * t - 0.2D, radius * t)
                .tint(0xFFFFFF).alpha(0.65D * AgilityArt.fade(k.age(), 3, SWIM_TICKS)));
        if (k.at(0)) {
            k.cone(CueMotifs.ground(k, "block", "dirt_clod"), ground.add(0.0D, 0.2D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D), 25.0D,
                    k.count(16), 0.15D, 0.4D);
            k.ring(CueMotifs.ground(k, "block", "dirt_clod"), ground.add(0.0D, 0.1D, 0.0D), radius * 0.6D, 14, 0.12D, 0.05D);
            MotionArt.impact(k, 1, ground.add(0.0D, 0.2D, 0.0D), 1.4D, 0, 6, SkillMaterial.EXCAVATION_SOIL.packed());
            k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.6D);
        }
    }

    /** A low ridge of the ground's own texture lies across the lane at the front, with dust at its crest. */
    static void rollingLoam(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 heading = AgilityArt.flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 front = k.ground();
        double fade = AgilityArt.fade(k.age(), 2, RIDGE_TICKS);
        k.mesh(0, AgilityArt.tongue(block, front.add(heading.multiply(0.5D)), heading.multiply(-1.0D), 1.4D, 1.5D, 0.45D, 0.9D * fade));
        if (k.at(0)) {
            k.scatter(CueMotifs.ground(k, "block", "dirt_clod"), front.add(0.0D, 0.5D, 0.0D), k.count(k.flag("end") ? 10 : 4), 0.7D, 0.05D);
            k.sound(k.flag("end") ? "minecraft:block.rooted_dirt.break" : "minecraft:block.gravel.step",
                    k.flag("end") ? 0.9D : 0.4D, k.flag("end") ? 0.6D : 0.9D);
        }
    }
}
