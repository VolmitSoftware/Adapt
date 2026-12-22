package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Discovery: Lookout Leap's lookout ring, Waymark Run's ink line and Studied Dodge's bent shot. */
final class AgilityPairCuesDiscovery {
    static final int LOOKOUT_TICKS = 24;
    static final int WAYMARK_TICKS = 20;
    static final int DODGE_TICKS = 10;
    private static final int MOST_PIPS = 12;
    private static final double PIP_SIZE = 0.15D;
    private static final double TOP_REACH = 160.0D;

    private AgilityPairCuesDiscovery() {
    }

    static void register(CueSet cues) {
        cues.cue("lookout_leap", LOOKOUT_TICKS, AgilityPairCuesDiscovery::lookoutLeap);
        cues.cue("waymark_run", WAYMARK_TICKS, AgilityPairCuesDiscovery::waymarkRun);
        cues.cue("studied_dodge", DODGE_TICKS, AgilityPairCuesDiscovery::studiedDodge);
    }

    /**
     * At the top of the jump a gust rings out under the feet and a brass map ring opens wider the farther the lookout
     * reaches, with one glint on it for each chest and cave it marked.
     */
    static void lookoutLeap(CueKit k) {
        Vec3 feet = k.anchor();
        int marks = Math.max(0, Math.min(MOST_PIPS, k.integer("loot", 0) + k.integer("caves", 0)));
        double reach = Math.max(0.0D, Math.min(1.0D, k.number("reach", TOP_REACH) / TOP_REACH));
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 10.0D));
        double radius = (1.2D + 1.6D * reach) * open;
        double alpha = 0.85D * k.envelope(3, 10);
        MotionArt.gust(k, 0, feet, Vec3.UP, 0.3D, 1.1D, 0, 10, SkillMaterial.AGILITY_AIR.packed());
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, feet.add(0.0D, 0.02D, 0.0D), Math.max(0.0D, radius - 0.07D), radius)
                .segments(48).tint(SkillMaterial.DISCOVERY_BRASS.packed()).alpha(alpha));
        for (int i = 0; i < marks; i++) {
            double angle = i * Math.PI * 2.0D / marks;
            Vec3 at = feet.add(Math.cos(angle) * radius, 0.08D, Math.sin(angle) * radius);
            k.mesh(2 + i, WorldMeshes.sprite(AgilityArt.STAR, at, PIP_SIZE, PIP_SIZE)
                    .tint(SkillMaterial.DISCOVERY_GLINT.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.spyglass.use", 1.0D, 1.0D);
        }
    }

    /** A line of map ink runs out along the ground toward the destination, longer while it is still far. */
    static void waymarkRun(CueKit k) {
        Vec3 toward = AgilityArt.flatUnit(k.vector("toward", k.heading()), k.heading());
        double far = Math.max(0.0D, Math.min(1.0D, k.number("distance", 64.0D) / 256.0D));
        double length = (1.6D + 1.4D * far) * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        Vec3 start = k.ground().add(0.0D, 0.03D, 0.0D);
        Vec3[] path = {Vec3.ZERO, toward.multiply(length * 0.5D), toward.multiply(length)};
        k.mesh(0, WorldMeshes.ribbon(AgilityArt.STREAK, start, path, new double[]{0.03D, 0.05D, 0.001D})
                .tint(SkillMaterial.DISCOVERY_BRASS.packed()).alpha(0.8D * k.envelope(3, 8)));
        MotionArt.gust(k, 1, k.ground(), 0.15D, 0.5D, 0, 8, SkillMaterial.AGILITY_AIR.packed());
    }

    /** The dodged shot's path bends away past the body, tinted from air to brass by how well the species is known. */
    static void studiedDodge(CueKit k) {
        double known = Math.max(0.0D, Math.min(1.0D, k.number("known", 0.0D)));
        Rgb tint = blend(SkillMaterial.AGILITY_AIR, SkillMaterial.DISCOVERY_BRASS, known);
        Vec3 flight = AgilityArt.flatUnit(k.vector("from", k.heading().multiply(-1.0D)), k.heading().multiply(-1.0D));
        Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
        Vec3 side = CueKit.side(flight);
        Vec3[] bend = {flight.multiply(-1.2D), side.multiply(0.35D), flight.multiply(0.9D).add(side.multiply(0.9D))};
        k.mesh(0, WorldMeshes.ribbon(AgilityArt.STREAK, chest, bend, new double[]{0.001D, 0.04D, 0.001D})
                .tint(tint.packed()).alpha(0.85D * k.envelope(1, 6)));
        if (k.at(0)) {
            k.scatter(k.dust(tint, 0.8F), chest.add(side.multiply(0.4D)), k.count(5), 0.25D, 0.02D);
        }
    }

    private static Rgb blend(Rgb from, Rgb to, double share) {
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * share),
                (int) Math.round(from.green() + (to.green() - from.green()) * share),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * share));
    }
}
