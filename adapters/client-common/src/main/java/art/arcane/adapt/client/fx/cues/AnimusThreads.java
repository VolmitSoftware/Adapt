package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** A few short gestures attached to the part of a construct doing the work. */
final class AnimusThreads {
    private AnimusThreads() {
    }

    static WorldMeshes.Mesh join(Vec3 at, int tint, double strength, double width, Vec3 root, Vec3 elbow, Vec3 hook, Vec3 tip) {
        return WorldMeshes.ribbon(MeshArt.BAND, at, new Vec3[]{root, elbow, hook, tip},
                new double[]{.003, width, width * .58, .002}).tint(tint).alpha(strength);
    }

    /** Leave the two jaws on the clicked face even when the player looks along it. */
    static void clasp(CueKit k, Vec3 face, Vec3 normal, double reach, double fade) {
        Vec3 along = CueKit.side(normal);
        Vec3 across = normal.cross(along).normalize();
        for (int jaw = 0; jaw < 2; jaw++) {
            double sign = jaw == 0 ? 1 : -1;
            Vec3 center = face.add(across.multiply(sign * reach * .61));
            k.mesh(jaw, WorldMeshes.card(MeshArt.BAND, center, new double[]{.002, .062, .032, .002},
                    new double[]{.49 * reach, .1 * reach, -.26 * reach, -.56 * reach})
                    .axis(along.multiply(sign)).across(across).tint(0xE6DFBB).alpha(fade));
        }
    }

    static void breathe(CueKit k, Vec3 at, int tint, double open, double fade) {
        Vec3 facing = k.heading();
        Vec3 side = CueKit.side(facing);
        for (int i = 0; i < 2; i++) {
            Vec3 wing = side.multiply((i == 0 ? 1 : -1) * (.14 + .58 * open));
            k.mesh(1 + i, join(at, tint, fade, .083, Vec3.ZERO, wing.multiply(.4).add(0, -.11, 0),
                    wing.add(0, .32 * open, 0), wing.multiply(.78).add(facing.multiply(-.34)).add(0, .54 * open, 0)));
        }
    }

    static WorldMeshes.Mesh gather(Vec3 at, double spread, double tug, double fade) {
        return join(at, GolemArt.ANIMUS, fade, .077, new Vec3(-spread, .03, -.12),
                new Vec3(-spread * .63, .21 * tug, .28), new Vec3(.42 * spread, .16 * tug, .32),
                new Vec3(spread, .08, -.21));
    }
}
