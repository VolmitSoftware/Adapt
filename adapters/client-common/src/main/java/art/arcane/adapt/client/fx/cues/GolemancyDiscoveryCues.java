package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Discovery: Pathfinder, Hoarded Grit and Watchful Frames. */
final class GolemancyDiscoveryCues {
    private static final int PATHFINDER_TICKS = 30;
    private static final int GRIT_TICKS = 10;
    private static final int GRIT_RUN = 5;
    private static final int FRAME_TICKS = 16;
    private static final int FRAME_SNAP = 3;
    private static final int FRAME_FADE = 6;
    private static final int RING_SLOTS = 3;
    private static final int EDGES = 12;
    private static final double MOST_RING = 12.0D;
    private static final double FRAME_BAR = 0.03D;
    private static final double FRAME_START = 1.6D;

    private GolemancyDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pathfinder", PATHFINDER_TICKS, GolemancyDiscoveryCues::pathfinder);
        cues.cue("hoarded_grit", GRIT_TICKS, GolemancyDiscoveryCues::hoardedGrit);
        cues.cue("watchful_frames", FRAME_TICKS, GolemancyDiscoveryCues::watchfulFrames);
    }

    /**
     * The survey lands: three rings of pale map ink rise from the ground at the target one after another, widening as
     * they go, with a brass glint at the middle and a few ink specks lifting off.
     */
    static void pathfinder(CueKit k) {
        double radius = Math.min(MOST_RING, Math.max(1.0D, k.number("radius", 4.0D)));
        Vec3 ground = k.groundAt(k.anchor());
        Vec3 base = (ground == null ? k.anchor() : ground).add(0.0D, 0.05D, 0.0D);
        int ink = SkillMaterial.DISCOVERY_GLINT.packed();
        for (int ring = 0; ring < RING_SLOTS; ring++) {
            int since = k.age() - ring * 4;
            if (since < 0 || since > 16) {
                continue;
            }
            double rise = Shells.ease((since + 1.0D) / 14.0D);
            double fade = Math.min(Shells.ease((since + 1.0D) / 3.0D), 1.0D - Shells.ease((since - 8.0D) / 8.0D));
            k.mesh(ring, GolemArt.edgeDisc(base.add(0.0D, 0.9D * rise, 0.0D), Vec3.UP, 0.4D + (radius - 0.4D) * rise * (1.0D - 0.2D * ring),
                    0.15D, ink, 0.45D * fade));
        }
        double glint = Math.sin(Math.PI * Math.min(1.0D, (k.age() + 1.0D) / 12.0D));
        if (k.age() < 12) {
            k.mesh(RING_SLOTS, GolemArt.mark(GolemArt.STAR, base.add(0.0D, 0.6D, 0.0D), 0.1D + 0.25D * glint, k.age() * 0.15D,
                    SkillMaterial.DISCOVERY_BRASS.packed(), glint));
        }
        if (k.every(4) && k.age() < 16) {
            k.scatter(k.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F), base, 2, radius * 0.5D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.spyglass.use", 0.6D, 1.0D);
        }
    }

    /**
     * Essence pays a save: a thin line runs from you toward the golem that paid for half a second, and when that golem
     * is in sight a small star flickers where the line ends.
     */
    static void hoardedGrit(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = k.vector("toward", Vec3.ZERO);
        double length = path.length();
        Vec3 reach = length > 6.0D ? path.multiply(6.0D / length) : path;
        Vec3 to = k.at(reach.x(), reach.y(), reach.z());
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 4.0D);
        GolemArt.rope(k::mesh, 0, 6, from, to, 0.0D, Shells.ease((k.age() + 1.0D) / GRIT_RUN), 0.025D, k.age() * 0.3D,
                SkillMaterial.GOLEMANCY_RUNE.packed(), fade);
        if (k.flag("sight")) {
            double flick = Math.sin(Math.PI * Math.min(1.0D, (k.age() + 1.0D) / k.lifetime()));
            k.mesh(6, GolemArt.mark(GolemArt.STAR, to, 0.1D + 0.25D * flick, k.age() * 0.2D, SkillMaterial.GOLEMANCY_RUNE.packed(), flick * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 0.6D);
        }
    }

    /**
     * An Insight frame snaps onto the ambusher: twelve thin bars outline a box around it, closing in from a wider box
     * over a few ticks, then fading out. The tint comes from the server.
     */
    static void watchfulFrames(CueKit k) {
        double width = Math.max(0.4D, k.number("width", 0.6D)) + 0.4D;
        double height = Math.max(0.4D, k.number("height", 1.8D)) + 0.3D;
        double snap = Shells.ease((k.age() + 1.0D) / FRAME_SNAP);
        double scale = FRAME_START - (FRAME_START - 1.0D) * snap;
        double fade = Math.min(snap, 1.0D - Shells.ease((k.age() - (k.lifetime() - FRAME_FADE)) / (double) FRAME_FADE));
        Rgb tint = k.color("tint", SkillMaterial.DISCOVERY_GLINT);
        Vec3 min = k.at(-width * 0.5D * scale, -height * 0.5D * scale, -width * 0.5D * scale);
        Vec3 max = k.at(width * 0.5D * scale, height * 0.5D * scale, width * 0.5D * scale);
        outline(k, min, max, tint.packed(), 0.8D * fade);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
        }
    }

    /** The twelve edges of the box from {@code min} to {@code max} as thin bars. */
    private static void outline(CueKit k, Vec3 min, Vec3 max, int tint, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        Vec3 size = max.subtract(min);
        int slot = 0;
        for (int corner = 0; corner < 8; corner++) {
            Vec3 from = corner(min, max, corner);
            for (int axis = 0; axis < 3; axis++) {
                if ((corner & (1 << axis)) != 0) {
                    continue;
                }
                double length = axis == 0 ? size.x() : axis == 1 ? size.y() : size.z();
                Vec3 along = axis == 0 ? new Vec3(length, 0.0D, 0.0D) : axis == 1 ? new Vec3(0.0D, length, 0.0D) : new Vec3(0.0D, 0.0D, length);
                Vec3 scale = new Vec3(axis == 0 ? length : FRAME_BAR, axis == 1 ? length : FRAME_BAR, axis == 2 ? length : FRAME_BAR);
                k.mesh(slot++, WorldMeshes.box(from.add(along.multiply(0.5D)), new Transform(Vec3.ZERO, Quat.IDENTITY, scale, Quat.IDENTITY))
                        .tint(tint).alpha(alpha));
            }
        }
        assert slot == EDGES;
    }

    private static Vec3 corner(Vec3 low, Vec3 high, int bits) {
        return new Vec3((bits & 1) == 0 ? low.x() : high.x(), (bits & 2) == 0 ? low.y() : high.y(),
                (bits & 4) == 0 ? low.z() : high.z());
    }
}
