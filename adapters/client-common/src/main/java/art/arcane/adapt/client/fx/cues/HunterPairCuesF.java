package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Excavation: Go to Ground's closing lid and bursting ground, Grit Blind's cloud on the creature's
 * face, and Tripping Ground's ring of earth round a held creature's feet. Soil is the partner material, bone and blood
 * the hunter's accents.
 */
final class HunterPairCuesF {
    private static final int SOIL = SkillMaterial.EXCAVATION_SOIL.packed();
    private static final Id DIRT = Id.minecraft("dirt");
    private static final int FLINT = SkillMaterial.EXCAVATION_FLINT.packed();
    private static final int BONE = SkillMaterial.HUNTER_BONE.packed();
    static final int SINK_TICKS = 14;
    static final int BURST_TICKS = 12;
    static final int GRIT_TICKS = 10;
    static final int HOLD_FALLBACK_TICKS = 20;
    private static final int LID_CLOSE_TICKS = 6;
    private static final int BURST_GROW_TICKS = 6;
    private static final int PLUME_POINTS = 4;
    private static final int PLUMES = 4;
    private static final int PILLARS = 6;
    private static final int PILLAR_RISE_TICKS = 4;
    private static final int PILLAR_SINK_TICKS = 5;
    private static final double LID_RADIUS = 0.7D;
    private static final double RING_HEIGHT = 0.45D;
    private static final double RING_RADIUS = 0.55D;

    private HunterPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.cue("go_to_ground", SINK_TICKS, HunterPairCuesF::goToGround);
        cues.cue("go_to_ground_burst", BURST_TICKS, HunterPairCuesF::goToGroundBurst);
        cues.cue("grit_blind", GRIT_TICKS, HunterPairCuesF::gritBlind);
        cues.timed("tripping_ground", HOLD_FALLBACK_TICKS, HunterPairCuesF::trippingGround);
    }

    /** Crumbs of the block the server names, dirt when it names none. */
    private static CueKit.Brush crumbs(CueKit k) {
        return k.item(k.id("block", DIRT));
    }

    private static double in(int age, int ticks) {
        return Math.min(1.0D, (age + 1.0D) / ticks);
    }

    /** A lid of soil spreads over the hole the hunter went down while a ring of earth sinks round it. */
    static void goToGround(CueKit k) {
        Vec3 floor = k.anchor().add(0.0D, 0.02D, 0.0D);
        double alpha = 0.85D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), 8, SINK_TICKS);
        double close = Shells.ease(in(k.age(), LID_CLOSE_TICKS));
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, floor, 0.0D, 0.1D + (LID_RADIUS - 0.1D) * close).tint(SOIL).alpha(alpha));
            double drop = 0.12D * k.age();
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, floor, 0.5D, 0.25D - drop, 0.5D - drop).tint(FLINT).alpha(alpha * 0.7D));
        }
        if (k.at(0)) {
            k.scatter(crumbs(k), floor, 6, 0.3D, 0.08D);
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.8D);
        }
    }

    /** The closed ground bursts: a soil ring runs out to the throw radius with four plumes standing on it, and a bone rim shows the armed hit. */
    static void goToGroundBurst(CueKit k) {
        Vec3 floor = k.anchor().add(0.0D, 0.02D, 0.0D);
        double radius = k.number("radius", 3.0D);
        double grow = Shells.ease(in(k.age(), BURST_GROW_TICKS));
        double alpha = 0.7D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), 6, BURST_TICKS);
        if (alpha > 0.0D) {
            double edge = Math.max(0.2D, radius * grow);
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, floor, edge * 0.8D, edge).tint(SOIL).alpha(alpha));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, floor, edge, 0.0D, 0.05D).tint(BONE).alpha(alpha * 0.8D));
            for (int plume = 0; plume < PLUMES; plume++) {
                double turn = Math.PI * 0.5D * plume + Math.PI * 0.25D;
                Vec3 out = new Vec3(Math.cos(turn), 0.0D, Math.sin(turn));
                double reach = Math.min(1.5D, radius * 0.5D) * grow;
                Vec3[] path = new Vec3[PLUME_POINTS];
                double[] widths = new double[PLUME_POINTS];
                for (int i = 0; i < PLUME_POINTS; i++) {
                    double along = i / (PLUME_POINTS - 1.0D);
                    path[i] = out.multiply(0.4D + reach * 0.3D * along).add(0.0D, reach * 0.9D * along, 0.0D);
                    widths[i] = 0.1D * (1.0D - 0.8D * along);
                }
                k.mesh(2 + plume, WorldMeshes.ribbon(MeshArt.BAND, floor, path, widths).tint(SOIL).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.scatter(crumbs(k), floor, 10, radius * 0.4D, 0.15D);
            k.sound("minecraft:block.gravel.break", 1.0D, 0.7D);
        }
    }

    /** A cloud of grit swells round the creature's head with a ring of it spinning out. */
    static void gritBlind(CueKit k) {
        Vec3 head = k.anchor();
        double grow = Shells.ease(in(k.age(), 5));
        double alpha = 0.6D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), 4, GRIT_TICKS);
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, head, 0.15D + 0.3D * grow).tint(SOIL).alpha(alpha));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, head, 0.2D + 0.35D * grow, -0.03D, 0.03D).tint(FLINT).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(crumbs(k), head, 8, 0.25D, 0.06D);
            k.sound("minecraft:block.gravel.break", 0.8D, 1.1D);
        }
    }

    /** Six pillars and a ring of earth close round the held creature's feet, then sink back as the hold ends. */
    static void trippingGround(CueKit k) {
        int total = k.integer("ticks", HOLD_FALLBACK_TICKS);
        Vec3 floor = k.anchor().add(0.0D, 0.02D, 0.0D);
        double rise = Shells.ease(in(k.age(), PILLAR_RISE_TICKS));
        double sink = HunterArt.fadeAfter(k.age(), total - PILLAR_SINK_TICKS, total);
        double height = RING_HEIGHT * rise * sink;
        double alpha = 0.85D * in(k.age(), 3);
        if (height > 0.01D) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, floor, RING_RADIUS, 0.0D, height).tint(SOIL).alpha(alpha));
            for (int pillar = 0; pillar < PILLARS; pillar++) {
                double turn = Math.PI * 2.0D * pillar / PILLARS;
                Vec3 base = new Vec3(Math.cos(turn) * RING_RADIUS, 0.0D, Math.sin(turn) * RING_RADIUS);
                Vec3[] path = {Vec3.ZERO, new Vec3(0.0D, height * 0.5D, 0.0D), new Vec3(0.0D, height * 1.25D, 0.0D)};
                k.mesh(1 + pillar, WorldMeshes.ribbon(MeshArt.BAND, floor.add(base), path, new double[]{0.1D, 0.09D, 0.03D}).tint(FLINT).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.scatter(crumbs(k), floor, 5, RING_RADIUS, 0.05D);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.9D);
        }
    }
}
