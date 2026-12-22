package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Axes: Bark Sprint's bark and Felling Blow's landing. */
final class AgilityPairCuesD {
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final int PEEL_TICKS = 10;

    private AgilityPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("bark_plates", 12, AgilityPairCuesD::barkPlates);
        cues.cue("felling_blow", 8, AgilityPairCuesD::fellingBlow);
    }

    // Bark strips curl off both shoulders and fall away; a refill peels four and chips fly, a hit on bark only chips.
    private static void barkPlates(CueKit k) {
        boolean refill = k.flag("refill");
        boolean struck = k.flag("struck");
        Vec3 chest = k.anchor();
        Vec3 side = CueKit.side(k.heading());
        if (k.at(0)) {
            k.scatter(k.block(OAK_LOG), chest.add(0.0D, 0.25D, 0.0D), refill ? 10 : struck ? 5 : 6, 0.35D, struck ? 0.08D : 0.03D);
            k.sound(struck ? "minecraft:block.wood.hit" : refill ? "minecraft:block.wood.break" : "minecraft:block.wood.place",
                    0.5D, refill ? 1.1D : struck ? 0.9D : 1.3D);
            if (!refill && !struck) {
                MotionArt.gust(k, 8, k.at(0.0D, -1.0D, 0.0D), 0.2D, 0.8D, 0, 6, SkillMaterial.AGILITY_AIR.packed());
            }
        }
        if (struck) {
            return;
        }
        double t = Math.min(1.0D, (k.age() + 1.0D) / PEEL_TICKS);
        int strips = refill ? 4 : 2;
        for (int i = 0; i < strips; i++) {
            double out = (i % 2 == 0 ? 1.0D : -1.0D) * (0.3D + 0.1D * (i / 2));
            Vec3 root = chest.add(side.multiply(out)).add(0.0D, 0.25D - 0.12D * (i / 2), 0.0D);
            Vec3[] curl = {Vec3.ZERO, side.multiply(out * 0.5D * t).add(0.0D, 0.06D * t, 0.0D),
                    side.multiply(out * 1.1D * t).add(0.0D, 0.04D * t - 0.5D * t * t, 0.0D)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, root, curl, new double[]{0.002D, 0.06D, 0.002D})
                    .tint(SkillMaterial.AXES_BARK.packed()).alpha(0.85D * (1.0D - t) * k.envelope(1, PEEL_TICKS)));
        }
    }

    // The fall's streak drops into the target; bark chips and a crack open on the hit, and a split shield shows its edge.
    private static void fellingBlow(CueKit k) {
        boolean split = k.flag("split");
        Vec3 hit = k.anchor();
        if (k.at(0)) {
            k.cone(k.block(OAK_LOG), hit, Vec3.UP, 55.0D, 12, 0.15D, 0.35D);
            k.sound("minecraft:block.wood.break", 0.8D, 0.8D);
        }
        if (split && k.at(2)) {
            k.cone(k.block(OAK_LOG), hit, k.heading().multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 50.0D, 8, 0.15D, 0.3D);
            k.sound("minecraft:item.shield.break", 0.8D, 1.0D);
        }
        double fall = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        Vec3[] streak = {new Vec3(0.0D, 1.4D * (1.0D - fall), 0.0D), new Vec3(0.0D, 0.7D * (1.0D - fall), 0.0D), Vec3.ZERO};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, hit, streak, new double[]{0.002D, 0.05D, 0.002D})
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.8D * k.envelope(0, 5)));
        MotionArt.impact(k, 1, hit, 0.9D, 0, 6, SkillMaterial.AXES_BARK.packed());
        MotionArt.crack(k, 2, hit, k.heading().multiply(-1.0D), 0.7D, 0, 8, SkillMaterial.AXES_STEEL.packed());
    }
}
