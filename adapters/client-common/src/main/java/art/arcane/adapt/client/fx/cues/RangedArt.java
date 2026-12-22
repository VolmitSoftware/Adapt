package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Geometry Ranged's cues share: air rings, two-tone strands, flat cards, tossed pieces and the camera cut. */
final class RangedArt {
    static final Id GUST = Shells.texture("gust");
    static final Id LEAVES = Shells.texture("leaves");
    static final Id GLYPH = Shells.texture("glyph");
    static final Id GLYPH_RING = Shells.texture("glyph_ring");
    static final int FLETCHING = SkillMaterial.RANGED_FLETCHING.packed();
    static final int LIGHT = SkillMaterial.RANGED_LIGHT.packed();
    static final double RIM = 0.04D;

    private RangedArt() {
    }

    /**
     * A flat air ring round {@code center} in the plane across {@code normal}, from {@code inner} to {@code outer}: the
     * body in {@code body}, its outer edge in {@code rim}. Uses slots {@code slot} and {@code slot + 1}.
     */
    static void ring(CueKit k, int slot, Vec3 center, Vec3 normal, double inner, double outer, int body, int rim,
                     double alpha) {
        if (alpha <= 0.0D || outer <= inner) {
            return;
        }
        double edge = Math.max(inner, outer - RIM);
        k.mesh(slot, WorldMeshes.disc(GUST, center, inner, edge).axis(normal).segments(24).tint(body).alpha(alpha));
        k.mesh(slot + 1, WorldMeshes.disc(GUST, center, edge, outer).axis(normal).segments(24).tint(rim).alpha(alpha));
    }

    /**
     * A strand from {@code head} to {@code tail}, its head half in {@code headTint} and its tail half in
     * {@code tailTint}. Uses slots {@code slot} and {@code slot + 1}.
     */
    static void twoTone(CueKit k, int slot, Id texture, Vec3 head, Vec3 tail, int headTint, int tailTint, double thickness,
                        double alpha, double scroll) {
        Vec3 middle = head.add(tail.subtract(head).multiply(0.5D));
        GearMeshes.strand(k, slot, texture, headTint, head, middle, thickness, alpha, scroll);
        GearMeshes.strand(k, slot + 1, texture, tailTint, middle, tail, thickness, alpha, scroll);
    }

    /** A flat square card {@code size} across, centred on {@code center}, lying in the plane across {@code normal}. */
    static WorldMeshes.Mesh square(Id texture, Vec3 center, Vec3 normal, double size) {
        Vec3 axis = GearMeshes.unit(normal, Vec3.UP);
        Vec3 along = Math.abs(axis.y()) > 0.9D ? new Vec3(0.0D, 0.0D, 1.0D) : Vec3.UP;
        Vec3 first = cross(axis, along).normalize();
        Vec3 second = cross(axis, first).normalize();
        double half = size * 0.5D;
        return WorldMeshes.card(texture, center, new double[]{half, half}, new double[]{half, -half}).axis(first).across(second);
    }

    /**
     * Where a piece thrown from {@code from} at {@code velocity} blocks a tick lies {@code ticks} later under
     * {@code gravity}: it falls until it reaches {@code floorY} and rests there.
     */
    static Vec3 tossed(Vec3 from, Vec3 velocity, double gravity, double floorY, double ticks) {
        double y = from.y() + velocity.y() * ticks - 0.5D * gravity * ticks * ticks;
        if (y > floorY) {
            return new Vec3(from.x() + velocity.x() * ticks, y, from.z() + velocity.z() * ticks);
        }
        double landed = landing(from.y() - floorY, velocity.y(), gravity);
        return new Vec3(from.x() + velocity.x() * landed, floorY, from.z() + velocity.z() * landed);
    }

    /** Ticks until a piece {@code height} above the floor, rising at {@code up}, lands under {@code gravity}. */
    static double landing(double height, double up, double gravity) {
        if (height <= 0.0D) {
            return 0.0D;
        }
        if (gravity <= 0.0D) {
            return up < 0.0D ? height / -up : Double.MAX_VALUE;
        }
        return (up + Math.sqrt(up * up + 2.0D * gravity * height)) / gravity;
    }

    /**
     * The far end of a strand from {@code head} toward {@code tail} cut where it first comes within {@code radius} of
     * {@code camera}; {@code tail} when it never does and null when {@code head} is already inside.
     */
    static Vec3 clip(Vec3 head, Vec3 tail, Vec3 camera, double radius) {
        Vec3 along = tail.subtract(head);
        Vec3 offset = head.subtract(camera);
        double a = along.dot(along);
        double c = offset.dot(offset) - radius * radius;
        if (c <= 0.0D) {
            return null;
        }
        if (a < 1.0E-12D) {
            return tail;
        }
        double b = 2.0D * offset.dot(along);
        double disc = b * b - 4.0D * a * c;
        if (disc < 0.0D) {
            return tail;
        }
        double enter = (-b - Math.sqrt(disc)) / (2.0D * a);
        return enter >= 0.0D && enter <= 1.0D ? head.add(along.multiply(enter)) : tail;
    }

    static Vec3 cross(Vec3 a, Vec3 b) {
        return new Vec3(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }

    static double clamp(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }
}
