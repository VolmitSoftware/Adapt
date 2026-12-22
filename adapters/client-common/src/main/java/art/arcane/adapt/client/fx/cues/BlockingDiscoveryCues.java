package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Discovery: the amber weak point a parry opens, the pale trail of a shot Foresight sends back, and
 * Spent Lore's ring of cover. Slate and glass carry the shield, brass and glint what study shows.
 */
final class BlockingDiscoveryCues {
    static final int MARK_TICKS = 80;
    static final int TRAIL_TICKS = 20;
    static final int RING_TICKS = 12;
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final int RING_SEGMENTS = 48;
    private static final int MOTES = 8;
    private static final double CROSS_GAP = 0.08D;
    private static final double CROSS_ARM = 0.28D;

    private BlockingDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.timed("weak_point", MARK_TICKS, BlockingDiscoveryCues::weakPoint);
        cues.timed("foresight", TRAIL_TICKS, BlockingDiscoveryCues::foresight);
        cues.timed("spent_lore", RING_TICKS, BlockingDiscoveryCues::spentLore);
    }

    /**
     * Weak Point, drawn by the owner's client alone on the parried creature ({@code target}, {@code height} tall): a
     * small brass ring with four crosshair arms at the weak spot, turned to the camera, for the opening's length, with a
     * chime and a few glyphs as it opens.
     */
    static void weakPoint(CueKit k) {
        Vec3 feet = k.entity("target");
        Vec3 base = feet == null ? k.anchor() : feet;
        Vec3 spot = base.add(0.0D, Math.max(0.5D, k.number("height", 1.8D)) * 0.6D, 0.0D);
        CueKit.Camera camera = k.camera();
        Vec3 toward = camera == null ? CueKit.flat(k.look()).multiply(-1.0D) : camera.position().subtract(spot);
        Vec3 normal = toward.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : toward.normalize();
        Vec3 right = CueKit.side(normal);
        Vec3 up = right.cross(normal).normalize();
        Vec3 out = spot.add(normal.multiply(0.3D));
        double alpha = 0.85D * k.envelope(3, 5);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, out, 0.16D, 0.2D).axis(normal).segments(16).tint(BRASS).alpha(alpha));
        Vec3[] arms = {right, right.multiply(-1.0D), up, up.multiply(-1.0D)};
        for (int arm = 0; arm < arms.length; arm++) {
            GearMeshes.strand(k, 1 + arm, GearMeshes.STRAND, BRASS, out.add(arms[arm].multiply(CROSS_GAP)),
                    out.add(arms[arm].multiply(CROSS_ARM)), 0.03D, alpha, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.1D);
            k.scatter(k.brush("glyph", "minecraft:enchant"), out, 4, 0.25D, 0.05D);
        }
    }

    /** Foresight, on a shot sent back: a pale glass trail behind it and a high spyglass note as it leaves. */
    static void foresight(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 motion = k.motion().lengthSquared() < 1.0E-6D ? k.look() : k.motion();
        Vec3 back = motion.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, -1.2D) : motion.normalize().multiply(-1.2D);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, GLASS, at.add(back), at, 0.06D, 0.7D * k.envelope(1, 6), k.age() * 0.2D);
        if (k.at(0)) {
            k.sound("minecraft:item.spyglass.use", 0.8D, 1.6D);
        }
    }

    /**
     * Spent Lore. Raised: a brass ring of {@code radius} laid on the ground with a thin glass edge inside it, glyphs
     * along it, for {@code ticks}; the enchanting table sounds as it rises. With {@code pulse}: end rod motes rise along
     * the ring. With {@code stopped}: a shot stopped at the edge, a clack and glass chips for one that {@code drops}, a
     * puff for one that is gone.
     */
    static void spentLore(CueKit k) {
        if (k.flag("stopped")) {
            if (k.at(0) && k.flag("drops")) {
                k.sound("minecraft:block.amethyst_block.hit", 0.8D, 1.2D);
                k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F), k.anchor(), 3, 0.15D, 0.02D);
            } else if (k.at(0)) {
                k.scatter(k.brush("minecraft:poof"), k.anchor(), 5, 0.2D, 0.02D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 ground = k.ground();
        if (k.flag("pulse")) {
            if (k.at(0)) {
                k.ring(k.brush("minecraft:end_rod"), ground.add(0.0D, 0.1D, 0.0D), radius, MOTES, 0.0D, 0.06D);
            }
            return;
        }
        double alpha = k.envelope(6, 10);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground, radius - 0.12D, radius + 0.12D).segments(RING_SEGMENTS)
                .tint(BRASS).alpha(0.7D * alpha));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground, radius - 0.3D, radius - 0.22D).segments(RING_SEGMENTS)
                .tint(GLASS).alpha(0.5D * alpha));
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.9D, 1.0D);
        }
        if (k.every(4)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            k.point(k.brush("glyph", "minecraft:enchant"),
                    ground.add(Math.cos(angle) * radius, 0.2D, Math.sin(angle) * radius), new Vec3(0.0D, 0.04D, 0.0D));
        }
    }
}
