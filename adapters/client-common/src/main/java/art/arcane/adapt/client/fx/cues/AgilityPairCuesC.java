package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Architect: Running Bridge's path, Surveyor's Run's chalk steps and Crow's Nest's perch. */
final class AgilityPairCuesC {
    /** The top face of a cell, corner by corner, closed. */
    private static final Vec3[] TOP_RIM = {new Vec3(-0.5D, 0.0D, -0.5D), new Vec3(0.5D, 0.0D, -0.5D),
            new Vec3(0.5D, 0.0D, 0.5D), new Vec3(-0.5D, 0.0D, 0.5D), new Vec3(-0.5D, 0.0D, -0.5D)};
    private static final double[] RIM_WIDTHS = {0.03D, 0.03D, 0.03D, 0.03D, 0.03D};
    private static final int CRACK_TICKS = 20;

    private AgilityPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.timed("bridge_slab", 8, AgilityPairCuesC::bridgeSlab);
        cues.cue("bridge_fade", 7, AgilityPairCuesC::bridgeFade);
        cues.cue("surveyors_run", 10, AgilityPairCuesC::surveyorsRun);
        cues.cue("crows_nest", 12, AgilityPairCuesC::crowsNest);
    }

    // The block lands with its own dust kicked off the heel and a scuff of air along the run; glass carries a chalk
    // rim that fades out before the pane cracks.
    private static void bridgeSlab(CueKit k) {
        Id block = k.id("block", AgilityArt.STONE);
        boolean glass = k.flag("glass");
        Vec3 heading = AgilityArt.flatUnit(k.vector("heading", k.heading()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 top = k.at(0.0D, 0.51D, 0.0D);
        if (k.at(0)) {
            k.scatter(k.block(block), top, 4, 0.25D, 0.05D);
            k.sound(glass ? "minecraft:block.glass.place" : "minecraft:block.stone.place", 0.35D, 1.1D);
        }
        if (k.age() < 5) {
            double t = (k.age() + 1.0D) / 5.0D;
            Vec3[] scuff = {heading.multiply(-0.45D), heading.multiply(-0.1D * t), heading.multiply(0.3D * t)};
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, top, scuff, new double[]{0.002D, 0.06D, 0.002D})
                    .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.5D * (1.0D - t)));
        }
        if (glass) {
            k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, top, TOP_RIM, RIM_WIDTHS)
                    .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.7D * k.envelope(3, CRACK_TICKS)));
        }
    }

    // The loose ends of the chalk rim come apart at different speeds, falling into the gap as the pane cracks.
    private static void bridgeFade(CueKit k) {
        for (int i = 0; i < 3; i++) {
            double t = Math.max(0.0D, (k.age() + 1.0D - i) / (7 - i));
            Vec3 corner = k.at(i == 1 ? -0.42D : 0.38D, 0.49D - t * t * (0.75D + i * 0.23D), i == 2 ? -0.4D : 0.3D);
            Vec3[] curl = {new Vec3(-0.09D, 0.25D * t, 0.0D), new Vec3(0.06D, 0.12D, 0.09D),
                    new Vec3(0.025D, 0.02D, 0.0D), new Vec3(-0.08D, -0.11D, 0.075D)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, corner, curl, new double[]{0.001D, 0.045D, 0.072D, 0.002D})
                    .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.76D * (1.0D - t)));
        }
        if (k.at(2)) {
            k.sound("minecraft:block.glass.break", 0.3D, 1.3D);
        }
    }

    // A chalk tick snaps onto the ground under the step; the survey's last step draws it longer, crosswise.
    private static void surveyorsRun(CueKit k) {
        int step = Math.max(1, k.integer("step", 1));
        int cap = Math.max(step, k.integer("cap", step));
        boolean last = step >= cap;
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 across = CueKit.side(heading);
        double reach = last ? 0.45D : 0.22D;
        double t = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        Vec3 ground = k.at(0.0D, 0.02D, 0.0D);
        Vec3[] tick = {across.multiply(-reach * t), Vec3.ZERO, across.multiply(reach * t)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, ground, tick, new double[]{0.002D, 0.05D, 0.002D})
                .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.8D * k.envelope(1, 6)));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), ground.add(0.0D, 0.05D, 0.0D), 3, 0.15D, 0.02D);
            k.point(k.dust(SkillMaterial.AGILITY_AIR, 0.5F), ground.add(heading.multiply(-0.2D)), heading.multiply(-0.03D));
            if (last) {
                k.sound("minecraft:block.calcite.hit", 0.4D, 1.5D);
            }
        }
    }

    // Feathers of air flick out from under the boots as the perch snaps in, then its mortar rim settles.
    private static void crowsNest(CueKit k) {
        Id block = k.id("block", AgilityArt.STONE);
        int size = Math.clamp(k.integer("size", 1), 1, 5);
        double half = size / 2.0D;
        Vec3 top = k.at(0.0D, 0.51D, 0.0D);
        if (k.at(0)) {
            k.scatter(k.block(block), top, 3 + size * 2, 0.3D * size, 0.08D);
            k.sound("minecraft:block.stone.place", 0.8D, 1.2D);
        }
        for (int i = 0; i < 4; i++) {
            double t = Math.min(1.0D, (k.age() + 1.0D) / 10.0D);
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), i * 90.0D + 45.0D);
            Vec3 root = top.add(out.multiply(half * 0.6D));
            Vec3[] feather = {Vec3.ZERO, out.multiply(0.25D * t).add(0.0D, 0.1D * t, 0.0D),
                    out.multiply(0.45D * t).add(0.0D, 0.06D * t - 0.3D * t * t, 0.0D)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, root, feather, new double[]{0.002D, 0.07D, 0.002D})
                    .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.7D * (1.0D - t)));
        }
        Vec3[] rim = new Vec3[TOP_RIM.length];
        for (int i = 0; i < TOP_RIM.length; i++) {
            rim[i] = TOP_RIM[i].multiply(size);
        }
        k.mesh(4, WorldMeshes.ribbon(MeshArt.BAND, top, rim, RIM_WIDTHS)
                .tint(SkillMaterial.ARCHITECT_MORTAR.packed()).alpha(0.6D * k.envelope(2, 6)));
    }
}
