package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed's shapes: dent rings at a contact point, linen wrap bands and strips, and flat cards that fall and settle. */
final class UnarmedArt {
    static final int LINEN = SkillMaterial.UNARMED_LINEN.packed();
    static final int WARM_WHITE = SkillMaterial.UNARMED_WARM_WHITE.packed();
    /** Height over the feet, reach to the side and reach ahead of a forearm, from the body. */
    static final double FOREARM_HEIGHT = 0.8D;
    static final double FOREARM_SIDE = 0.32D;
    static final double FOREARM_FORWARD = 0.2D;
    private static final double GRAVITY = 0.04D;

    private UnarmedArt() {
    }

    /**
     * A hollow ring facing along {@code normal} at {@code center}: it opens from {@code from} to {@code to} over
     * {@code grow} ticks and fades from {@code alpha} to nothing by tick {@code gone}. Returns false once gone.
     */
    static boolean dent(CueKit k, int slot, Vec3 center, Vec3 normal, double from, double to, int grow, double width, int tint,
                        double alpha, int gone) {
        int age = k.age();
        if (age >= gone || alpha <= 0.0D) {
            return false;
        }
        double radius = from + (to - from) * Shells.ease(Math.min(1.0D, (age + 1.0D) / Math.max(1, grow)));
        double strength = alpha * (1.0D - age / (double) gone);
        k.mesh(slot, WorldMeshes.disc(MeshArt.BAND, center, Math.max(0.005D, radius - width), radius).axis(unit(normal))
                .segments(24).tint(tint).alpha(strength));
        return true;
    }

    /** A flat rectangle {@code length} along {@code along} and {@code width} along {@code across}, centred on {@code center}. */
    static WorldMeshes.Mesh card(Vec3 center, Vec3 along, Vec3 across, double length, double width) {
        double half = width * 0.5D;
        return WorldMeshes.card(MeshArt.BAND, center, new double[]{half, half}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(unit(along)).across(across);
    }

    /**
     * A card thrown from {@code from} at {@code velocity} on tick {@code start}, tumbling as it falls to {@code floorY},
     * where it lies flat and fades out by tick {@code end}.
     */
    static void fallingCard(CueKit k, int slot, Vec3 from, Vec3 velocity, double length, double width, double floorY, int start,
                            int end, int tint, double alpha) {
        int t = k.age() - start;
        if (t < 0 || k.age() >= end || alpha <= 0.0D) {
            return;
        }
        double drop = from.y() - floorY;
        double reach = velocity.y() * velocity.y() + 2.0D * GRAVITY * Math.max(0.0D, drop);
        double land = (velocity.y() + Math.sqrt(reach)) / GRAVITY;
        double fade = 1.0D - Math.max(0.0D, (k.age() - (end - 3.0D)) / 3.0D);
        Vec3 level = CueKit.flat(velocity).lengthSquared() > 1.0E-6D ? CueKit.flat(velocity).normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        if (t < land) {
            Vec3 at = from.add(velocity.x() * t, velocity.y() * t - 0.5D * GRAVITY * t * t, velocity.z() * t);
            double spin = t * 0.7D;
            Vec3 along = level.multiply(Math.cos(spin)).add(0.0D, Math.sin(spin), 0.0D);
            k.mesh(slot, card(at, along, CueKit.side(level), length, width).tint(tint).alpha(alpha * fade));
            return;
        }
        Vec3 rest = new Vec3(from.x() + velocity.x() * land, floorY + 0.01D, from.z() + velocity.z() * land);
        k.mesh(slot, card(rest, level, CueKit.side(level), length, width).tint(tint).alpha(alpha * fade));
    }

    /** Where a falling point thrown from {@code from} at {@code velocity} is {@code t} ticks later, stopped at {@code floorY}. */
    static Vec3 fall(Vec3 from, Vec3 velocity, double t, double floorY) {
        double y = from.y() + velocity.y() * t - 0.5D * GRAVITY * t * t;
        if (y > floorY) {
            return from.add(velocity.x() * t, y - from.y(), velocity.z() * t);
        }
        double drop = from.y() - floorY;
        double land = (velocity.y() + Math.sqrt(velocity.y() * velocity.y() + 2.0D * GRAVITY * Math.max(0.0D, drop))) / GRAVITY;
        return new Vec3(from.x() + velocity.x() * land, floorY, from.z() + velocity.z() * land);
    }

    /** The forearm point of the followed body on the main or off side, at forearm height. */
    static Vec3 forearm(CueKit k, boolean mainHand) {
        Vec3 forward = forward(k);
        return k.anchor().add(0.0D, FOREARM_HEIGHT, 0.0D).add(k.handSide(mainHand).multiply(FOREARM_SIDE))
                .add(forward.multiply(FOREARM_FORWARD));
    }

    /** Level unit vector the followed body faces. */
    static Vec3 forward(CueKit k) {
        double yaw = Math.toRadians(k.bodyYaw());
        return new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
    }

    /**
     * A wrap of linen wound round {@code axis} at {@code center}: a band of {@code radius}, {@code length} long, the
     * texture repeated so it reads as {@code turns} turns.
     */
    static void wrap(CueKit k, int slot, Vec3 center, Vec3 axis, double radius, double length, int turns, int tint, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(MeshArt.BAND, center, radius, -length * 0.5D, length * 0.5D).axis(unit(axis)).segments(10)
                .repeat(turns).tint(tint).alpha(alpha));
    }

    /** The floor height under {@code at}, or a block under it when nothing is in reach. */
    static double floorY(CueKit k, Vec3 at) {
        Vec3 ground = k.groundAt(at);
        return ground == null ? at.y() - 1.0D : ground.y();
    }

    static Vec3 unit(Vec3 vector) {
        return vector.lengthSquared() > 1.0E-9D ? vector.normalize() : Vec3.UP;
    }
}
