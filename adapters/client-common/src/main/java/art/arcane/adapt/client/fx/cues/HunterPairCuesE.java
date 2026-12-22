package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter leading Brewing: Marked Dose's ring and drop, Reflex Swig's ready swirl and gulp, Bitter Blood's returning stream. */
final class HunterPairCuesE {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    static final int DOSE_TICKS = 16;
    static final int READY_TICKS = 20;
    static final int SWIG_TICKS = 8;
    static final int STREAM_TICKS = 12;
    private static final int RING_POINTS = 12;
    private static final int ARC_POINTS = 6;
    private static final int STREAM_POINTS = 6;
    private static final double ARC_RADIUS = 0.3D;
    private static final double ARC_SWEEP = 1.7D;

    private HunterPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("marked_dose", DOSE_TICKS, HunterPairCuesE::markedDose);
        cues.cue("reflex_ready", READY_TICKS, HunterPairCuesE::reflexReady);
        cues.cue("reflex_swig", SWIG_TICKS, HunterPairCuesE::reflexSwig);
        cues.cue("bitter_blood", STREAM_TICKS, HunterPairCuesE::bitterBlood);
    }

    /** A ring in the potion's colour opens round the dosed creature while one red drop falls off its edge. */
    static void markedDose(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_VAPOUR);
        double radius = k.number("radius", 0.5D) * (0.85D + 0.25D * Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        double alpha = 0.8D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), DOSE_TICKS - 5, DOSE_TICKS);
        if (alpha > 0.0D) {
            Vec3[] loop = new Vec3[RING_POINTS + 1];
            double[] widths = new double[RING_POINTS + 1];
            for (int i = 0; i <= RING_POINTS; i++) {
                double turn = Math.PI * 2.0D * i / RING_POINTS;
                loop[i] = forward.multiply(Math.cos(turn) * radius).add(side.multiply(Math.sin(turn) * radius));
                widths[i] = 0.035D;
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), loop, widths).tint(color.packed()).alpha(alpha));
        }
        if (k.age() >= 2) {
            Vec3 from = k.anchor().add(side.multiply(radius * 0.9D));
            int fall = k.age() - 2;
            Vec3 tip = HunterArt.fallen(from, fall, Double.NaN);
            Vec3 top = fall < 2 ? tip.add(0.0D, 0.12D, 0.0D) : HunterArt.fallen(from, fall - 2, Double.NaN);
            WorldMeshes.Mesh drop = HunterArt.drop(top, tip, 0.05D, BLOOD, HunterArt.fadeAfter(k.age(), 7, DOSE_TICKS));
            if (drop != null) {
                k.mesh(1, drop);
            }
        }
        if (k.at(0)) {
            k.scatter(k.dust(color, 0.6F), k.anchor(), 4, radius * 0.6D, 0.02D);
            k.sound("minecraft:block.brewing_stand.brew", 0.25D, 1.4D);
        }
    }

    /** Two short arcs of the potion's colour circle the drinker's head, turning once a second. */
    static void reflexReady(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_VAPOUR);
        double spin = k.age() * 0.35D;
        double alpha = 0.7D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), READY_TICKS - 5, READY_TICKS);
        if (alpha <= 0.0D) {
            return;
        }
        for (int arc = 0; arc < 2; arc++) {
            Vec3[] path = new Vec3[ARC_POINTS];
            double[] widths = new double[ARC_POINTS];
            for (int i = 0; i < ARC_POINTS; i++) {
                double turn = spin + arc * Math.PI + ARC_SWEEP * i / (ARC_POINTS - 1);
                path[i] = new Vec3(Math.cos(turn) * ARC_RADIUS, 0.04D * i * (arc == 0 ? 1.0D : -1.0D), Math.sin(turn) * ARC_RADIUS);
                widths[i] = 0.02D + 0.015D * Math.sin(Math.PI * i / (ARC_POINTS - 1));
            }
            k.mesh(arc, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, widths).tint(color.packed()).alpha(alpha));
        }
    }

    /** One gulp: a small ring of the potion's colour opens at the mouth and drops away, with the drink and the bottle. */
    static void reflexSwig(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_VAPOUR);
        Vec3 forward = k.heading();
        Vec3 side = CueKit.side(forward);
        Vec3 centre = k.anchor().add(forward.multiply(0.2D));
        double share = Math.min(1.0D, (k.age() + 1.0D) / (SWIG_TICKS - 2.0D));
        double radius = 0.08D + 0.22D * Shells.ease(share);
        double alpha = 0.8D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), 2, SWIG_TICKS);
        if (alpha > 0.0D) {
            Vec3[] loop = new Vec3[RING_POINTS + 1];
            double[] widths = new double[RING_POINTS + 1];
            for (int i = 0; i <= RING_POINTS; i++) {
                double turn = Math.PI * 2.0D * i / RING_POINTS;
                loop[i] = side.multiply(Math.cos(turn) * radius).add(Vec3.UP.multiply(Math.sin(turn) * radius));
                widths[i] = 0.03D;
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, centre.add(0.0D, -0.05D * k.age(), 0.0D), loop, widths).tint(color.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.dust(color, 0.6F), centre, 5, 0.12D, 0.02D);
            k.sound("minecraft:entity.generic.drink", 0.7D, 1.2D);
        }
        if (k.at(4)) {
            k.sound("minecraft:item.bottle.fill", 0.5D, 1.2D);
        }
    }

    /** A winding stream of blood leaves the hunter and runs to the attacker, ending in a puff of brew vapour. */
    static void bitterBlood(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 delta = k.vector("to", from).subtract(from);
        if (delta.lengthSquared() < 1.0E-6D) {
            return;
        }
        Vec3 side = CueKit.side(delta.normalize());
        double reach = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        double alpha = 0.8D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), STREAM_TICKS - 5, STREAM_TICKS);
        if (alpha > 0.0D) {
            for (int strand = 0; strand < 2; strand++) {
                Vec3[] path = new Vec3[STREAM_POINTS];
                double[] widths = new double[STREAM_POINTS];
                for (int i = 0; i < STREAM_POINTS; i++) {
                    double along = i / (STREAM_POINTS - 1.0D);
                    double sway = Math.sin(along * Math.PI * 2.0D + k.age() * 0.6D + strand * Math.PI) * 0.12D * Math.sin(along * Math.PI);
                    path[i] = delta.multiply(along * reach).add(side.multiply(sway));
                    widths[i] = 0.045D * (1.0D - 0.5D * along);
                }
                int tint = strand == 0 ? BLOOD : SkillMaterial.BREWING_VAPOUR.packed();
                k.mesh(strand, WorldMeshes.ribbon(MeshArt.BAND, from, path, widths).tint(tint).alpha(alpha * (strand == 0 ? 1.0D : 0.6D)));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.witch.throw", 0.4D, 0.7D);
        }
        if (k.at(7)) {
            k.scatter(k.dust(SkillMaterial.BREWING_VAPOUR, 0.6F), from.add(delta), 5, 0.25D, 0.02D);
        }
    }
}
