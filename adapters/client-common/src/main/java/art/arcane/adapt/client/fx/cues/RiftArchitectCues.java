package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Rift's coded cues for the abilities it leads with Architect: Sky Footing, Mortar Mark and Beat the Bounds. */
final class RiftArchitectCues {
    private static final int FLOOR_TICKS = 14;
    private static final int MARK_TICKS = 600;
    private static final int BOUNDS_TICKS = 40;
    private static final int BOX = 2;
    private static final int MOVED = 1;
    private static final double LINE_GAP = 2.0D;
    private static final int LINE_MAX = 128;

    private RiftArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.cue("sky_footing", FLOOR_TICKS, RiftArchitectCues::skyFooting);
        cues.timed("mortar_mark", MARK_TICKS, RiftArchitectCues::mortarMark);
        cues.timed("beat_the_bounds", BOUNDS_TICKS, RiftArchitectCues::beatTheBounds);
    }

    /**
     * The floor forms: a violet ripple runs out from the feet across the glass with end-rod sparks on its front and a
     * chalk rim at the edge. When it is about to go ({@code cracking}) white glass chips fall from the square instead.
     */
    private static void skyFooting(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 1.5D));
        Vec3 floor = k.at(0.0D, 0.03D, 0.0D);
        if (k.flag("cracking")) {
            if (k.at(0)) {
                k.scatter(k.block(Id.minecraft("white_stained_glass")), floor, k.count(6 + (int) (radius * 4)), radius * 0.7D, 0.04D);
                k.sound("minecraft:block.glass.break", 0.5D, 1.4D);
            }
            MeshArt.ring(k, MeshArt.RIPPLE, floor, radius, 0.0D, 0.08D, FLOOR_TICKS, SkillMaterial.ARCHITECT_CHALK.packed());
            return;
        }
        if (k.at(0)) {
            MeshArt.ring(k, MeshArt.RIPPLE, floor, 0.3D, (radius - 0.3D) / (FLOOR_TICKS - 4), 0.18D, FLOOR_TICKS,
                    SkillMaterial.RIFT_VIOLET.packed());
            MeshArt.ring(k, MeshArt.RIPPLE, floor, radius, 0.0D, 0.06D, FLOOR_TICKS, SkillMaterial.ARCHITECT_CHALK.packed());
            k.sound("minecraft:block.amethyst_cluster.place", 0.7D, 1.1D);
            k.sound("minecraft:block.glass.place", 0.6D, 1.2D);
        }
        int age = k.age();
        if (age < FLOOR_TICKS - 4) {
            double front = 0.3D + (radius - 0.3D) * age / (FLOOR_TICKS - 4.0D);
            k.ring(k.brush("minecraft:end_rod"), floor.add(0.0D, 0.05D, 0.0D), front, k.count(6 + age), 0.01D, 0.01D);
        }
    }

    /**
     * A Brickbat tag: a faint violet ring the width of the creature circles its feet until the tag ends, with a grain
     * of mortar now and then. A {@code swapped} run is the brick coming home: its pop and a puff of mortar dust.
     */
    private static void mortarMark(CueKit k) {
        double width = Math.max(0.3D, k.number("width", 0.5D));
        if (k.flag("swapped")) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F), k.handPoint(true), 4, 0.1D, 0.01D);
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.4D);
            }
            return;
        }
        Vec3 feet = k.at(0.0D, 0.04D, 0.0D);
        double alpha = 0.35D * k.envelope(3, 5);
        k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, feet, Math.max(0.02D, width - 0.08D), width)
                .segments(24).tint(SkillMaterial.RIFT_VIOLET.packed()).alpha(alpha));
        if (k.every(20)) {
            k.ring(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.5F), feet, width, 3, 0.0D, 0.01D);
        }
    }

    /**
     * The ward: a low band of portal motes on the guide line, one every two blocks, a circle of {@code radius} or a box
     * of {@code radius} by {@code width}. A {@code kind} of moved is a mob taken out: portal motes wrap it and the
     * enderman sound plays low.
     */
    private static void beatTheBounds(CueKit k) {
        int kind = k.integer("kind", 0);
        double halfX = k.number("radius", 1.0D);
        double halfZ = k.number("width", halfX);
        if (kind == MOVED) {
            if (k.at(0)) {
                k.spiral(k.brush("minecraft:portal"), k.anchor(), Vec3.UP, 0.45D, 1.8D, 2.0D, k.count(18), 0.0D, 0.02D, 0.0D);
                k.scatter(k.dust(SkillMaterial.RIFT_VIOLET, 0.7F), k.at(0.0D, 1.0D, 0.0D), 6, 0.3D, 0.02D);
                k.sound("minecraft:entity.enderman.teleport", 0.3D, 1.2D);
            }
            return;
        }
        if (!k.every(4)) {
            return;
        }
        Vec3 base = k.at(0.0D, 0.2D, 0.0D);
        Vec3 drift = new Vec3(0.0D, 0.01D, 0.0D);
        for (Vec3 point : outline(kind == BOX, halfX, halfZ)) {
            k.point(k.brush("minecraft:portal"), base.add(point), drift);
        }
    }

    private static List<Vec3> outline(boolean box, double halfX, double halfZ) {
        List<Vec3> points = new ArrayList<>();
        if (!box) {
            int count = Math.min(LINE_MAX, Math.max(8, (int) Math.ceil(2.0D * Math.PI * halfX / LINE_GAP)));
            for (int i = 0; i < count; i++) {
                double angle = 2.0D * Math.PI * i / count;
                points.add(new Vec3(Math.cos(angle) * halfX, 0.0D, Math.sin(angle) * halfX));
            }
            return points;
        }
        for (double x = -halfX; x <= halfX && points.size() < LINE_MAX; x += LINE_GAP) {
            points.add(new Vec3(x, 0.0D, -halfZ));
            points.add(new Vec3(x, 0.0D, halfZ));
        }
        for (double z = -halfZ + LINE_GAP; z < halfZ && points.size() < LINE_MAX; z += LINE_GAP) {
            points.add(new Vec3(-halfX, 0.0D, z));
            points.add(new Vec3(halfX, 0.0D, z));
        }
        return points;
    }
}
