package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Architect: leaves rising through a grown stamp with saplings popping from the
 * hand, a green wash sweeping across a weathered build, and a block of a build growing back from its centre.
 */
final class HerbalismPairCuesD {
    private static final int GRAFT_TICKS = 16;
    private static final int WASH_TICKS = 20;
    private static final int MORTAR_TICKS = 14;
    private static final int MOST_LEAVES = 12;
    private static final int PHASE_SAPLING = 1;

    private HerbalismPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("grafted_template", GRAFT_TICKS, HerbalismPairCuesD::graftedTemplate);
        cues.cue("overgrowth", WASH_TICKS, HerbalismPairCuesD::overgrowth);
        cues.cue("living_mortar", MORTAR_TICKS, HerbalismPairCuesD::livingMortar);
    }

    /**
     * A grown stamp: leaf cards rise from the bottom of the grown volume and settle, inside a faint chalk ring at its
     * base. Sapling phase: sapling chips pop up from the hand, one leaf card for each.
     */
    static void graftedTemplate(CueKit k) {
        int blocks = Math.max(1, k.integer("blocks", 1));
        Vec3 at = k.anchor();
        double t = Shells.ease((k.age() + 1.0D) / GRAFT_TICKS);
        double alpha = Looks.strength(k, 1, 6) * k.firstPersonFade(at);
        if (k.integer("phase", 0) == PHASE_SAPLING) {
            Id sapling = k.id("sapling", Id.minecraft("oak_sapling"));
            int chips = Math.min(4, blocks);
            for (int chip = 0; chip < chips; chip++) {
                double angle = chip * Math.PI * 2.0D / chips + 0.3D;
                Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
                Vec3 base = at.add(out.multiply(0.12D * t)).add(0.0D, 0.35D * t - 0.25D * t * t, 0.0D);
                k.mesh(chip, HerbalismArt.leaf(base, out.add(0.0D, 1.0D, 0.0D).normalize(), CueKit.side(out), 0.12D,
                        SkillMaterial.HERBALISM_LEAF.packed(), alpha));
            }
            if (k.at(0)) {
                k.scatter(k.item(sapling), at, chips + 1, 0.08D, 0.06D);
            }
            return;
        }
        Vec3 size = k.vector("size", new Vec3(0.5D, 0.5D, 0.5D));
        int leaves = Math.min(MOST_LEAVES, blocks);
        for (int leaf = 0; leaf < leaves; leaf++) {
            double u = fraction(leaf, 0.618D) * 2.0D - 1.0D;
            double w = fraction(leaf, 0.381D) * 2.0D - 1.0D;
            double lift = Math.min(1.0D, t * (1.2D + fraction(leaf, 0.27D) * 0.6D));
            Vec3 base = at.add(size.x() * u * 0.9D, -size.y() + 2.0D * size.y() * lift * 0.85D, size.z() * w * 0.9D);
            Vec3 axis = new Vec3(u * 0.3D, 1.0D, w * 0.3D).normalize();
            k.mesh(leaf, HerbalismArt.leaf(base, axis, CueKit.side(axis), 0.16D, SkillMaterial.HERBALISM_LEAF.packed(), alpha));
        }
        double ring = Math.max(size.x(), size.z()) + 0.2D;
        k.mesh(MOST_LEAVES, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.02D - size.y(), 0.0D), ring, -0.02D, 0.02D)
                .axis(Vec3.UP).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.4D * alpha * (1.0D - t)));
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:happy_villager"), at, Math.min(8, 2 + blocks / 8), Math.max(size.x(), size.z()), 0.02D);
            k.sound("minecraft:block.azalea_leaves.place", 0.8D, 1.0D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.grass.place", 0.6D, 0.9D);
        }
    }

    /**
     * A weathering stroke: a thin leaf-green wash sweeps along the long side of the selection, shedding a leaf at its
     * edge, with a moss or vine tick as each row turns.
     */
    static void overgrowth(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 size = k.vector("size", new Vec3(0.5D, 0.5D, 0.5D));
        int palette = k.integer("palette", 0);
        int blocks = Math.max(1, k.integer("blocks", 1));
        boolean alongX = size.x() >= size.z();
        double length = alongX ? size.x() : size.z();
        double t = (k.age() + 1.0D) / WASH_TICKS;
        double offset = -length + 2.0D * length * Shells.ease(t);
        Vec3 sweep = alongX ? new Vec3(offset, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, offset);
        Vec3 extent = alongX ? new Vec3(0.12D, size.y() * 2.0D + 0.1D, size.z() * 2.0D + 0.1D)
                : new Vec3(size.x() * 2.0D + 0.1D, size.y() * 2.0D + 0.1D, 0.12D);
        double alpha = 0.35D * Looks.strength(k, 3, 6) * k.firstPersonFade(at);
        int tint = palette == 3 ? SkillMaterial.ARCHITECT_MORTAR.packed() : SkillMaterial.HERBALISM_LEAF.packed();
        k.mesh(0, WorldMeshes.box(at.add(sweep), new Transform(Vec3.ZERO, Quat.IDENTITY, extent, Quat.IDENTITY))
                .tint(tint).alpha(alpha));
        Vec3 edge = at.add(sweep).add(0.0D, size.y(), 0.0D);
        k.mesh(1, HerbalismArt.leaf(edge, Vec3.UP, alongX ? new Vec3(0.0D, 0.0D, 1.0D) : new Vec3(1.0D, 0.0D, 0.0D), 0.18D,
                SkillMaterial.HERBALISM_LEAF.packed(), alpha * 2.0D));
        if (k.at(0)) {
            k.sound("minecraft:block.moss.place", 0.8D, 1.0D);
        }
        if (k.age() > 0 && k.every(Math.max(2, WASH_TICKS / Math.min(8, blocks)))) {
            k.sound(palette == 2 ? "minecraft:block.vine.place" : "minecraft:block.moss.place", 0.35D, 1.1D);
            k.point(k.brush("adapt:leaf_fall", "minecraft:composter").tint(SkillMaterial.HERBALISM_LEAF), edge,
                    new Vec3(0.0D, -0.02D, 0.0D));
        }
    }

    /**
     * A block of a build grows back: a mortar block swells from its centre to full size over {@code ticks}, root dust
     * kicks at its base, and the block's own place sound lands with a few of its chips as it stands.
     */
    static void livingMortar(CueKit k) {
        Vec3 at = k.anchor();
        int ticks = Math.max(1, k.integer("ticks", 10));
        Id block = k.id("block", Id.minecraft("stone"));
        double grow = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / ticks));
        double alpha = 0.6D * (k.age() <= ticks ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - ticks) / 3.0D)) * k.firstPersonFade(at);
        double side = 0.1D + 0.9D * grow;
        k.mesh(0, WorldMeshes.box(at, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(side, side, side), Quat.IDENTITY))
                .tint(SkillMaterial.ARCHITECT_MORTAR.packed()).alpha(alpha));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HERBALISM_ROOT, 0.8F), at.add(0.0D, -0.45D, 0.0D), 3, 0.35D, 0.01D);
        }
        if (k.at(ticks)) {
            k.scatter(k.block(block), at, 4, 0.3D, 0.03D);
            k.sound(k.id("sound", Id.minecraft("block.stone.place")).toString(), 0.8D, 1.0D);
        }
    }

    private static double fraction(int index, double step) {
        double value = (index + 1) * step;
        return value - Math.floor(value);
    }
}
