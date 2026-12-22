package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Excavation: a pinch of dug soil flying to the belt and a dirt puff off the
 * chest when loam pays a hit, a sod bomb leaving the dig and bursting in a soil ring with grass blades, and soil and
 * roots swirling down where Rootway sinks and bursting up where it surfaces.
 */
final class HerbalismExcavationCues {
    private static final int GUT_TICKS = 8;
    private static final int MORTAR_TICKS = 12;
    private static final int ROOTWAY_TICKS = 12;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id GRASS = Id.minecraft("grass_block");
    private static final Id ROOTS = Id.minecraft("rooted_dirt");

    private HerbalismExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("earthen_gut", GUT_TICKS, HerbalismExcavationCues::earthenGut);
        cues.cue("sod_mortar", MORTAR_TICKS, HerbalismExcavationCues::sodMortar);
        cues.cue("rootway", ROOTWAY_TICKS, HerbalismExcavationCues::rootway);
    }

    /**
     * Bank phase: one chip of the dug block arcs from the block to the belt. Pay phase: dirt chips burst off the chest,
     * more for a bigger hit, under a short root-brown band.
     */
    static void earthenGut(CueKit k) {
        Vec3 at = k.anchor();
        if (k.integer("phase", 0) == 0) {
            if (k.at(0)) {
                Vec3 belt = k.vector("belt", at.add(0.0D, 1.0D, 0.0D));
                Vec3 toward = belt.subtract(at).multiply(1.0D / GUT_TICKS);
                k.point(k.block(k.id("block", DIRT)), at.add(0.0D, 0.5D, 0.0D), toward.add(0.0D, 0.06D, 0.0D));
            }
            return;
        }
        Vec3 chest = at.add(0.0D, 1.1D, 0.0D);
        double fade = Math.max(0.0D, 1.0D - k.age() / (double) GUT_TICKS) * k.firstPersonFade(chest);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, chest, 0.35D + 0.05D * k.age(), -0.03D, 0.03D).axis(Vec3.UP)
                .tint(SkillMaterial.HERBALISM_ROOT.packed()).alpha(0.45D * fade));
        if (k.at(0)) {
            int chips = Math.min(10, 3 + (int) Math.ceil(k.number("paid", 1.0D)));
            k.scatter(k.block(DIRT), chest, chips, 0.3D, 0.08D);
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.9D);
        }
    }

    /**
     * Launch phase: grass chips shed from the dig toward the target. Burst phase: a soil ring opens to the burst radius
     * and grass blades rise in it, one for each sprout, with the grass and rooted dirt break sounds.
     */
    static void sodMortar(CueKit k) {
        Vec3 at = k.anchor();
        if (k.integer("phase", 0) == 0) {
            if (k.at(0)) {
                Vec3 target = k.vector("target", at);
                Vec3 heading = target.subtract(at);
                Vec3 nudge = heading.lengthSquared() <= 1.0E-4D ? Vec3.UP : heading.normalize();
                k.point(k.block(GRASS), at, nudge.multiply(0.15D).add(0.0D, 0.1D, 0.0D));
                k.scatter(k.block(DIRT), at, 3, 0.2D, 0.03D);
            }
            return;
        }
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        double t = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / (MORTAR_TICKS * 0.5D)));
        double fade = Math.max(0.0D, 1.0D - k.age() / (double) MORTAR_TICKS) * k.firstPersonFade(at);
        Vec3 ground = at.add(0.0D, 0.05D, 0.0D);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, ground, radius * t, -0.04D, 0.04D).axis(Vec3.UP)
                .tint(SkillMaterial.EXCAVATION_SOIL.packed()).alpha(0.55D * fade));
        int blades = Math.min(9, Math.max(0, k.integer("grown", 0)));
        for (int blade = 0; blade < blades; blade++) {
            double angle = blade * Math.PI * 2.0D / Math.max(1, blades) + 0.4D;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 base = ground.add(out.multiply(radius * 0.5D)).add(0.0D, 0.2D * t, 0.0D);
            k.mesh(1 + blade, HerbalismArt.leaf(base, Vec3.UP, CueKit.side(out), 0.14D,
                    SkillMaterial.HERBALISM_LEAF.packed(), fade));
        }
        if (k.at(0)) {
            k.ring(k.block(DIRT), ground, radius, 12, 0.08D, 0.12D);
            k.sound("minecraft:block.grass.break", 1.0D, 0.8D);
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
        }
    }

    /**
     * Sink phase: soil and root chips swirl down into the ground as a root band closes around the feet. Exit phase: they
     * burst up from the surfacing spot as the band opens.
     */
    static void rootway(CueKit k) {
        Vec3 at = k.anchor();
        boolean sink = k.integer("phase", 0) == 0;
        Vec3 crossed = k.vector("crossed", Vec3.ZERO).withY(0.0D);
        Vec3 along = crossed.lengthSquared() <= 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : crossed.normalize();
        double t = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / ROOTWAY_TICKS));
        double fade = Math.max(0.0D, 1.0D - k.age() / (double) ROOTWAY_TICKS) * k.firstPersonFade(at);
        double band = sink ? 0.9D * (1.0D - t) + 0.2D : 0.2D + 0.9D * t;
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.05D, 0.0D), band, -0.03D, 0.03D).axis(Vec3.UP)
                .tint(SkillMaterial.HERBALISM_ROOT.packed()).alpha(0.5D * fade));
        if (k.at(0)) {
            Vec3 lean = along.multiply(sink ? 0.04D : -0.04D);
            k.ring(k.block(DIRT), at.add(0.0D, 0.2D, 0.0D), 0.6D, 8, sink ? -0.05D : 0.06D, sink ? -0.08D : 0.14D);
            k.point(k.block(ROOTS), at.add(0.0D, 0.4D, 0.0D), lean.add(0.0D, sink ? -0.06D : 0.12D, 0.0D));
            k.sound(sink ? "minecraft:block.rooted_dirt.break" : "minecraft:block.gravel.break", 0.9D, 0.8D);
        }
    }
}
