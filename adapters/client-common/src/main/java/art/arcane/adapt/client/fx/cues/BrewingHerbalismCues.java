package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Brewing paired with Herbalism: ivy that climbs to a flier and pulls it down, the green wave of a tonic over a field,
 * and the gold sweep of a reaping splash.
 */
final class BrewingHerbalismCues {
    private static final int STRANDS = 3;
    private static final int KNOTS = 9;
    private static final int LEAVES = 4;
    private static final int RELEASE_TICKS = 6;
    private static final double STRAND_RADIUS = 0.26D;
    private static final double TWIST = 3.2D;
    private static final double SWEEP_ARC = 1.3D;
    private static final int PULSE_TICKS = 12;
    private static final int REAP_TICKS = 10;

    private BrewingHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.timed("strangling_ivy", 40, BrewingHerbalismCues::stranglingIvy);
        cues.cue("growth_pulse", PULSE_TICKS, BrewingHerbalismCues::growthPulse);
        cues.cue("reaping_splash", REAP_TICKS, BrewingHerbalismCues::reapingSplash);
    }

    /**
     * Three strands of ivy grow up from the ground to the creature, then shorten and pull it down to the ground, wrap
     * its lower half while it is held and wither away when it lets go. The brew's colour shows as a mist at the root.
     */
    static void stranglingIvy(CueKit k) {
        Rgb brew = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 top = k.vector("top", k.anchor()).subtract(k.anchor());
        Vec3 rest = k.vector("rest", k.anchor()).subtract(k.anchor());
        double height = Math.max(0.5D, k.number("height", 1.0D));
        int climb = Math.max(1, k.integer("climb", 6));
        int drag = Math.max(1, k.integer("drag", 10));
        int ticks = k.integer("ticks", k.lifetime());
        int age = k.age();
        double reach = top.y() + height * 0.5D;
        double wrap = rest.y() + height * 0.5D;
        double head;
        if (age < climb) {
            head = reach * Shells.ease((age + 1.0D) / climb);
        } else if (age < climb + drag) {
            head = reach + (wrap - reach) * Shells.ease((age - climb + 1.0D) / drag);
        } else {
            head = wrap;
        }
        head *= Shells.ease((ticks - age) / (double) RELEASE_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.vine.place", 0.6D, 0.9D);
            k.scatter(k.dust(brew, 0.6F), k.anchor().add(rest.x(), 0.2D, rest.z()), 6, 0.3D, 0.02D);
        }
        if (k.at(climb)) {
            k.sound("minecraft:block.cave_vines.pick_berries", 0.7D, 0.8D);
        }
        if (k.at(Math.max(1, ticks - RELEASE_TICKS))) {
            k.sound("minecraft:block.vine.break", 0.6D, 0.9D);
        }
        if (head <= 0.02D) {
            return;
        }
        double wrapRadius = age >= climb + drag ? STRAND_RADIUS * 1.35D : STRAND_RADIUS;
        for (int strand = 0; strand < STRANDS; strand++) {
            Vec3[] points = new Vec3[KNOTS];
            double[] widths = new double[KNOTS];
            for (int knot = 0; knot < KNOTS; knot++) {
                double t = knot / (KNOTS - 1.0D);
                double angle = strand * 2.0D * Math.PI / STRANDS + t * TWIST;
                double radius = wrapRadius * (0.4D + 0.6D * t);
                points[knot] = new Vec3(top.x() + Math.cos(angle) * radius, head * t, top.z() + Math.sin(angle) * radius);
                widths[knot] = 0.045D * (1.0D - 0.5D * t);
            }
            int tint = (strand == STRANDS - 1 ? brew : SkillMaterial.HERBALISM_LEAF).packed();
            k.mesh(strand, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths).tint(tint).alpha(0.9D));
        }
        for (int leaf = 0; leaf < LEAVES; leaf++) {
            double t = (leaf + 1.0D) / (LEAVES + 1.0D);
            double angle = leaf * 1.9D + t * TWIST;
            Vec3 base = new Vec3(top.x() + Math.cos(angle) * wrapRadius * (0.4D + 0.6D * t), head * t,
                    top.z() + Math.sin(angle) * wrapRadius * (0.4D + 0.6D * t));
            Vec3 out = new Vec3(Math.cos(angle), 0.35D, Math.sin(angle));
            k.mesh(STRANDS + leaf, HerbalismArt.leaf(k.anchor().add(base), out, Vec3.UP.cross(out), 0.22D,
                    SkillMaterial.HERBALISM_LEAF.packed(), 0.9D));
        }
    }

    /** A band of green light rolls out over the field from the burst, with sparks riding its edge. */
    static void growthPulse(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        double spread = Shells.ease((k.age() + 1.0D) / PULSE_TICKS);
        double fade = Shells.ease((k.lifetime() - k.age()) / (double) PULSE_TICKS);
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:item.bone_meal.use", 0.45D, 1.2D);
        }
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, ground, radius * spread, 0.0D, 0.12D).segments(32)
                .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.7D * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, ground, radius * spread * 0.82D, 0.0D, 0.06D).segments(32)
                .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(0.5D * fade));
        if (k.every(2)) {
            k.ring(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), ground, radius * spread, 10, 0.0D, 0.12D);
        }
    }

    /** A pale gold blade sweeps round the field while a ring of cut stalks' dust rolls outward ahead of it. */
    static void reapingSplash(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Rgb gold = k.color("color", SkillMaterial.HERBALISM_POLLEN);
        double spread = Shells.ease((k.age() + 1.0D) / REAP_TICKS);
        double fade = Shells.ease((k.lifetime() - k.age()) / (double) REAP_TICKS);
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:item.hoe.till", 0.7D, 1.1D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.crop.break", 0.7D, 1.0D);
        }
        double from = k.progress() * 2.0D * Math.PI;
        k.mesh(0, WorldMeshes.arcBand(MeshArt.BAND, ground.add(0.0D, 0.3D, 0.0D), radius * spread, -0.05D, 0.05D, from,
                from + SWEEP_ARC).segments(16).tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.85D * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, ground, radius * spread, 0.0D, 0.1D).segments(32)
                .tint(gold.packed()).alpha(0.55D * fade));
        if (k.every(2)) {
            k.ring(k.dust(gold, 0.55F), ground, radius * spread, 14, 0.05D, 0.25D);
        }
    }
}
