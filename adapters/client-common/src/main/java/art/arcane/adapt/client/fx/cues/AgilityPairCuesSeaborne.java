package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility pair cues with Seaborne: Water Runner rings the water at each footfall with a spray wake peeling off behind,
 * and Harpoon Leap traces the trident's line in air and foam while the runner rides it, then throws a ring of water
 * where it lands.
 */
final class AgilityPairCuesSeaborne {
    static final int RUNNER_TICKS = 10;
    static final int HARPOON_TICKS = 12;
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final int FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    private static final double SURFACE = 0.05D;
    private static final double BODY = 0.9D;

    private AgilityPairCuesSeaborne() {
    }

    static void register(CueSet cues) {
        cues.cue("water_runner", RUNNER_TICKS, AgilityPairCuesSeaborne::waterRunner);
        cues.cue("harpoon_leap", HARPOON_TICKS, AgilityPairCuesSeaborne::harpoonLeap);
    }

    /**
     * A ripple spreads on the surface under the foot and two thin sheets of foam peel off behind along the run; the
     * first step of a run splashes louder than the patter that follows.
     */
    static void waterRunner(CueKit k) {
        Vec3 heading = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D));
        Vec3 forward = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : k.heading();
        Vec3 foot = k.at(0.0D, SURFACE, 0.0D);
        boolean start = k.flag("start");
        MeshArt.ring(k, MeshArt.RIPPLE, foot, start ? 0.5D : 0.3D, 0.08D, 0.08D, RUNNER_TICKS - 2, FOAM);
        double t = (k.age() + 1.0D) / k.lifetime();
        Vec3 back = forward.multiply(-t);
        for (int sign : new int[]{-1, 1}) {
            Vec3 side = CueKit.side(forward).multiply(sign * t);
            double rise = t * (1.0D - t) * 0.9D;
            Vec3[] wake = {Vec3.ZERO, back.multiply(0.3D).add(side.multiply(0.35D)).add(0.0D, rise, 0.0D),
                    back.multiply(0.8D).add(side.multiply(0.6D)).add(0.0D, rise * 0.8D, 0.0D), back.multiply(1.2D).add(side)};
            k.mesh(sign + 1, WorldMeshes.ribbon(MeshArt.BAND, foot, wake, new double[]{0.001D, 0.07D, 0.03D, 0.001D})
                    .tint(WATER).alpha(k.envelope(1, 5)));
        }
        if (k.at(0)) {
            k.point(k.brush("minecraft:splash"), k.at(0.0D, 0.2D, 0.0D), Vec3.ZERO);
            if (start) {
                k.sound("minecraft:entity.player.splash.high_speed", 0.5D, 1.3D);
            } else {
                k.sound("minecraft:entity.player.splash", 0.2D, 1.8D);
            }
        }
    }

    /**
     * Riding: a thin air streak runs along the line with bubbles strung on it. Arriving: a water ring spreads as wide as
     * the landing's reach and the trident hit sounds; Storm Strike's own bolt is the lightning.
     */
    static void harpoonLeap(CueKit k) {
        if (k.flag("arrive")) {
            double radius = k.number("radius", 2.0D);
            boolean wet = k.flag("wet");
            Vec3 ground = k.at(0.0D, SURFACE, 0.0D);
            MeshArt.ring(k, MeshArt.RIPPLE, ground, 0.4D, radius / HARPOON_TICKS, 0.14D, HARPOON_TICKS - 2, WATER);
            MotionArt.impact(k, 0, k.at(0.0D, 0.4D, 0.0D), 0.9D, 0, 6, wet ? FOAM : AIR);
            if (k.at(0)) {
                k.ring(k.brush("minecraft:splash"), ground, radius, 12, 0.05D, 0.08D);
                k.sound("minecraft:item.trident.hit", 0.9D, 1.0D);
            }
            return;
        }
        Vec3 path = k.vector("path", k.heading());
        Vec3 from = k.at(0.0D, BODY, 0.0D);
        Vec3 to = from.add(path);
        MeshArt.streak(k, MeshArt.BAND, from, to, 0.06D, HARPOON_TICKS - 2, AIR);
        if (k.at(0)) {
            k.line(k.brush("minecraft:bubble"), from, to, 10, Vec3.ZERO);
            k.sound("minecraft:item.trident.riptide_1", 0.7D, 1.2D);
        }
    }
}
