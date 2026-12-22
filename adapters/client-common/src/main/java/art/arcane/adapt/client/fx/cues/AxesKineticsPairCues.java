package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Kinetics: Momentum Throw, Timber and Counterweight. The axe draws the
 * action in bark and steel; Kinetics draws the result in white air with orange only at the impact edge.
 */
final class AxesKineticsPairCues {
    private static final int AIR = SkillMaterial.KINETICS_AIR.packed();
    private static final int IMPACT = SkillMaterial.KINETICS_IMPACT.packed();
    private static final int MAX_CHARGES = 3;

    private AxesKineticsPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("momentum_streak", 12, AxesKineticsPairCues::momentumStreak);
        cues.cue("momentum_burst", 10, AxesKineticsPairCues::momentumBurst);
        cues.cue("timber_fling", 12, AxesKineticsPairCues::timberFling);
        cues.cue("timber_thud", 8, AxesKineticsPairCues::timberThud);
        cues.cue("counterweight_brace", 8, AxesKineticsPairCues::counterweightBrace);
        cues.cue("counterweight_release", 8, AxesKineticsPairCues::counterweightRelease);
    }

    /**
     * Momentum Throw, in flight. A white air streak trails the flying axe along its motion, thicker the nearer the throw
     * came to the damage cap ({@code share}), fading out over the last 5 ticks.
     */
    static void momentumStreak(CueKit k) {
        double share = Math.max(0.0D, Math.min(1.0D, k.number("share", 0.5D)));
        Vec3 axe = k.anchor();
        Vec3 back = k.motion().multiply(-(1.5D + share));
        double fade = k.envelope(1, 5) * k.nearCamera(axe);
        GearMeshes.strand(k, 0, GearMeshes.STRAND, AIR, axe, axe.add(back), 0.05D + 0.05D * share, 0.7D * fade, k.age() * 0.2D);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.jump", 0.4D, 1.4D);
        }
    }

    /**
     * Momentum Throw, landing. Pressure rings in white air spread from the impact, wider with the smash {@code force},
     * the outer one edged orange; two breeze gusts at the contact and a wind burst.
     */
    static void momentumBurst(CueKit k) {
        double force = Math.max(1.0D, k.number("force", 1.5D));
        Vec3 ground = k.anchor().add(0.0D, 0.05D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, AIR, ground, 0.3D, 1.2D * force, 0, 8);
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, IMPACT, ground, 0.8D * force, 1.6D * force, 2, 8);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:gust", "minecraft:cloud"), k.anchor(), Vec3.UP, 60.0D, 2, 0.05D, 0.1D);
            k.sound("minecraft:entity.breeze.wind_burst", 0.8D, 1.0D);
        }
    }

    /**
     * Timber, the fling. Bark chips burst off the body at the swing, then a low dust streak trails it along its
     * {@code velocity} for the flight's {@code ticks}, fading over 5.
     */
    static void timberFling(CueKit k) {
        Vec3 velocity = k.vector("velocity", new Vec3(0.0D, 0.0D, 0.0D));
        int ticks = Math.max(4, Math.min(12, k.integer("ticks", 12)));
        Vec3 body = k.anchor().add(0.0D, 0.3D, 0.0D);
        Vec3 heading = CueKit.flat(velocity);
        if (k.age() < ticks && heading.lengthSquared() > 1.0E-6D) {
            double fade = k.envelope(0, 5);
            Vec3 tail = body.subtract(heading.normalize().multiply(Math.min(3.0D, velocity.length() * 1.5D)));
            GearMeshes.streak(k, 0, GearMeshes.STRAND, AxesArt.BARK, tail, body, 0.12D * fade + 0.02D, 0, ticks);
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:bark", "minecraft:crit"), body, 4, 0.25D, 0.1D);
            k.sound("minecraft:item.axe.strip", 0.7D, 0.8D);
        }
    }

    /**
     * Timber, a strike. An orange-edged impact ring at the struck creature's middle, facing along the body's
     * {@code velocity}, and a short cone of dust thrown forward; a low mace thud.
     */
    static void timberThud(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 heading = CueKit.flat(k.vector("velocity", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 normal = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : Vec3.UP;
        Vec3 contact = k.anchor().add(0.0D, height * 0.5D, 0.0D);
        double share = GearMeshes.window(k, 0, 8);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, IMPACT, contact, normal, 0.1D, 0.3D + 0.6D * Math.max(0.0D, share), 0.0D,
                GearMeshes.flare(share));
        if (k.at(0)) {
            k.cone(k.brush("minecraft:dust_plume", "minecraft:poof"), contact, normal, 40.0D, 3, 0.05D, 0.15D);
            k.sound("minecraft:item.mace.smash_ground", 0.4D, 0.9D);
        }
    }

    /**
     * Counterweight, a shove resisted. A small bark-brown ring digs in at the feet, dust puffs kicked back against the
     * {@code push}, one more puff per held charge ({@code charges}, up to 3); a soft wood knock.
     */
    static void counterweightBrace(CueKit k) {
        int charges = Math.max(1, Math.min(MAX_CHARGES, k.integer("charges", 1)));
        Vec3 push = CueKit.flat(k.vector("push", new Vec3(0.0D, 0.0D, 0.0D)));
        Vec3 feet = k.anchor().add(0.0D, 0.03D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, AxesArt.BARK, feet, 0.2D, 0.5D + 0.1D * charges, 0, 6);
        if (k.at(0)) {
            Vec3 against = push.lengthSquared() > 1.0E-6D ? push.normalize().multiply(-1.0D).add(0.0D, 0.4D, 0.0D) : Vec3.UP;
            k.cone(k.brush("minecraft:dust_plume", "minecraft:poof"), feet, against, 50.0D, 1 + charges, 0.03D, 0.08D);
            k.sound("minecraft:block.wood.hit", 0.4D, 0.8D);
        }
    }

    /**
     * Counterweight, the release. Pressure rings run along the push axis from the swinger ({@code from}) into the
     * target, one per spent charge ({@code charges}), the last edged orange; a soft anvil landing.
     */
    static void counterweightRelease(CueKit k) {
        int charges = Math.max(1, Math.min(MAX_CHARGES, k.integer("charges", 1)));
        Vec3 target = k.anchor().add(0.0D, 0.9D, 0.0D);
        Vec3 from = k.vector("from", target).add(0.0D, 0.9D, 0.0D);
        Vec3 axis = CueKit.flat(target.subtract(from));
        Vec3 normal = axis.lengthSquared() > 1.0E-6D ? axis.normalize() : Vec3.UP;
        for (int ring = 0; ring < charges; ring++) {
            double share = GearMeshes.window(k, ring, 6);
            int tint = ring == charges - 1 ? IMPACT : AIR;
            Vec3 center = target.add(normal.multiply(0.25D * ring + 0.4D * Math.max(0.0D, share)));
            GearMeshes.face(k, ring, GearMeshes.SHOCK, tint, center, normal, 0.15D, 0.45D + 0.15D * ring, 0.0D,
                    GearMeshes.flare(share));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.3D, 1.4D);
        }
    }
}
