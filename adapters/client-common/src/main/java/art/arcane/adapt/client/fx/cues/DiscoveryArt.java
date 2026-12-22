package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Discovery's shared marks: the brass glint of a find, the point of the held item, liquid beads and the struck face. */
final class DiscoveryArt {
    static final Id STAR = Shells.texture("star");
    static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    static final int GLINT = SkillMaterial.DISCOVERY_GLINT.packed();
    static final double GRAVITY = 0.04D;

    private DiscoveryArt() {
    }

    /** One brass star card {@code half} blocks wide either side of {@code at}. */
    static void star(CueKit k, int slot, Vec3 at, double half, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        k.mesh(slot, WorldMeshes.sprite(STAR, at, half * 2.0D, half * 2.0D).tint(BRASS).alpha(alpha));
    }

    /** A star card laid in the plane of a block face, its normal {@code face}. */
    static void faceStar(CueKit k, int slot, Vec3 at, Vec3 face, double half, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        k.mesh(slot, WorldMeshes.disc(STAR, at, 0.0D, half).axis(face).segments(4).turn(Math.PI * 0.25D).tint(BRASS).alpha(alpha));
    }

    /**
     * Where the main hand's item is for this viewer: for the actor in first person the held item's place on the screen,
     * low beside the centre; for everyone else the hand beside the body.
     */
    static Vec3 held(CueKit k) {
        if (k.firstPersonActor()) {
            Vec3 view = k.handView(true);
            if (view != null) {
                return view;
            }
        }
        return k.handPoint(true);
    }

    /** A small bead of liquid. */
    static void bead(CueKit k, int slot, Vec3 at, double radius, int tint, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        k.mesh(slot, WorldMeshes.sphere(MeshArt.BAND, at, radius, 6, 0.0D, 1.0D).segments(8).tint(tint).alpha(alpha));
    }

    /** A flat pool of liquid on the ground. */
    static void pool(CueKit k, int slot, Vec3 floor, double radius, int tint, double alpha) {
        if (alpha <= 0.01D || radius <= 0.01D) {
            return;
        }
        k.mesh(slot, WorldMeshes.disc(MeshArt.BAND, floor, 0.0D, radius).segments(16).tint(tint).alpha(alpha));
    }

    /** A small solid piece, {@code size} blocks across, turned by {@code spin}. */
    static void piece(CueKit k, int slot, Vec3 at, FxPiece shape, double size, double spin, int tint,
                      double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        Quat turn = Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) spin);
        Transform pose = new Transform(Vec3.ZERO, turn, new Vec3(size * 0.5D, size, size * 0.5D), Quat.IDENTITY);
        k.mesh(slot, WorldMeshes.piece(at, shape, pose).tint(tint).alpha(alpha));
    }

    /** The unit normal of the brushed face the server sent as {@code face}; the top face without one. */
    static Vec3 face(CueKit k) {
        Vec3 face = k.vector("face", Vec3.UP);
        return face.lengthSquared() < 1.0E-6D ? Vec3.UP : face.normalize();
    }

    /** A point dropped from {@code from} under gravity for {@code ticks}, never below {@code floor}. */
    static Vec3 fall(Vec3 from, Vec3 push, double ticks, double floor) {
        double t = Math.max(0.0D, ticks);
        Vec3 at = from.add(push.multiply(t)).add(0.0D, -0.5D * GRAVITY * t * t, 0.0D);
        return at.y() < floor ? new Vec3(at.x(), floor, at.z()) : at;
    }

    /** The level look of the cue, south when it has none. */
    static Vec3 facing(CueKit k) {
        Vec3 look = CueKit.flat(k.look());
        return look.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : look.normalize();
    }

    /** Linear 0 to 1 from {@code from} to {@code to}, clamped. */
    static double span(double value, double from, double to) {
        return to <= from ? (value >= to ? 1.0D : 0.0D) : Math.max(0.0D, Math.min(1.0D, (value - from) / (to - from)));
    }

    /** Alpha that rises over {@code in} ticks from {@code start} and falls to 0 at {@code end}, over {@code out} ticks. */
    static double envelope(int age, int start, int in, int end, int out) {
        if (age < start || age >= end) {
            return 0.0D;
        }
        double rise = in <= 0 ? 1.0D : Math.min(1.0D, (age - start + 1.0D) / in);
        double fall = out <= 0 ? 1.0D : Math.min(1.0D, (end - age) / (double) out);
        return Math.min(rise, fall);
    }
}
