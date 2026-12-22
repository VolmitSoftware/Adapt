package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Discovery leading Excavation: Discovery's brass where the ground is read, Excavation's soil and the dug
 * block itself where it moves.
 */
final class DiscoveryExcavationCues {
    private static final Id SAND = Id.minecraft("sand");
    private static final int RING_POINTS = 16;
    private static final int SURFACE_REACH = 6;
    private static final double SURFACE_PROBE = 3.0D;

    private DiscoveryExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.timed("unearth", 60, DiscoveryExcavationCues::unearth);
        cues.cue("underway", 12, DiscoveryExcavationCues::underway);
        cues.cue("dig_in", 10, DiscoveryExcavationCues::digIn);
    }

    /**
     * Unearth, for everyone: a soil-brown ripple rolls out over the ground from the shovel to the edge of the clear
     * while crumbs of the dug block kick up along its front, with one low rumble.
     */
    static void unearth(CueKit k) {
        Id block = k.id("block", SAND);
        double radius = Math.max(1.0D, k.number("radius", 7.0D));
        int ticks = Math.max(1, k.lifetime());
        Vec3 floor = k.ground();
        if (k.at(0)) {
            MeshArt.ring(k, MeshArt.RIPPLE, floor, 0.6D, radius / ticks, 0.35D, ticks, SkillMaterial.EXCAVATION_SOIL.packed());
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.5D);
        }
        if (k.every(2)) {
            double front = 0.6D + radius * Shells.ease((k.age() + 1.0D) / ticks);
            k.ring(k.block(block), floor.add(0.0D, 0.1D, 0.0D), front, k.count(RING_POINTS), 0.05D, 0.12D);
        }
    }

    /**
     * Underway, for everyone: while the diver travels, a puff of the ground they move through rises from the surface
     * above them with a muffled step; where they surface, a ring of crumbs ripples out.
     */
    static void underway(CueKit k) {
        Id block = k.id("block", SAND);
        if (k.flag("surface")) {
            Vec3 floor = k.ground();
            if (k.at(0)) {
                MeshArt.ring(k, MeshArt.RIPPLE, floor, 0.3D, 0.12D, 0.25D, k.lifetime(), SkillMaterial.EXCAVATION_SOIL.packed());
                k.ring(k.block(block), floor.add(0.0D, 0.1D, 0.0D), 0.6D, k.count(RING_POINTS), 0.12D, 0.15D);
                k.sound("minecraft:block.sand.break", 0.8D, 0.7D);
            }
            return;
        }
        Vec3 top = k.groundAt(k.anchor().add(0.0D, SURFACE_PROBE, 0.0D), SURFACE_REACH);
        Vec3 puff = top == null ? k.anchor().add(0.0D, 2.0D, 0.0D) : top;
        if (k.at(0)) {
            k.scatter(k.block(block), puff, k.count(5), 0.3D, 0.05D);
            k.sound("minecraft:block.sand.step", 0.35D, 0.6D);
        }
        double alpha = 0.6D * DiscoveryArt.envelope(k.age(), 0, 2, k.lifetime(), 6);
        if (alpha > 0.01D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, puff, 0.25D + 0.03D * k.age(), 6, 0.0D, 1.0D).segments(8)
                    .tint(SkillMaterial.EXCAVATION_SOIL.packed()).alpha(alpha));
        }
    }

    /**
     * Dig In, for everyone: motes of the dug block fly from the dug face into the digger's chest and a brass glint
     * closes on it, with a quiet rooted-dirt settle.
     */
    static void digIn(CueKit k) {
        Id block = k.id("block", SAND);
        Vec3 chest = k.anchor();
        Vec3 from = k.vector("from", chest);
        double pull = Shells.ease((k.age() + 1.0D) / 6.0D);
        Vec3 mote = from.add(chest.subtract(from).multiply(pull));
        double alpha = 0.8D * DiscoveryArt.envelope(k.age(), 0, 1, k.lifetime(), 4);
        if (alpha > 0.01D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, mote, 0.09D * (1.0D - 0.5D * pull), 6, 0.0D, 1.0D).segments(8)
                    .tint(SkillMaterial.EXCAVATION_SOIL.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.line(k.block(block), from, chest, k.count(4), chest.subtract(from).multiply(0.08D));
            k.sound("minecraft:block.rooted_dirt.place", 0.4D, 0.9D);
        }
        double glint = k.nearCamera(chest) * DiscoveryArt.envelope(k.age(), 4, 1, k.lifetime(), 4);
        if (glint > 0.01D) {
            DiscoveryArt.star(k, 1, chest, 0.1D, glint);
        }
    }
}
