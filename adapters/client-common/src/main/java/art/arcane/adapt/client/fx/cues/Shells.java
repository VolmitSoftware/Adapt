package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Textured shells for cues: spheres whose 64 pixel tiles cover four blocks, so their texels match the world's. */
final class Shells {
    private static final double TILE_BLOCKS = 4.0D;
    private static final int RINGS = 16;
    private static final double[] POLE_FADES = poleFades();

    private Shells() {
    }

    static Id texture(String name) {
        return Id.adapt("textures/fx/" + name + ".png");
    }

    /** Whole tiles round a circle of {@code radius}, at least two. */
    static int tiles(double radius) {
        return Math.max(2, (int) Math.round(Math.PI * 2.0D * radius / TILE_BLOCKS));
    }

    /** A full sphere tiled at world texel size, fading out at its poles where the tiles pinch. */
    static WorldMeshes.Mesh sphere(Id texture, Vec3 center, double radius) {
        return sphere(texture, center, radius, radius);
    }

    /** As {@link #sphere(Id, Vec3, double)}, tiled for {@code full}, the radius the shell grows to or shrinks from. */
    static WorldMeshes.Mesh sphere(Id texture, Vec3 center, double radius, double full) {
        int tiles = tiles(full);
        return WorldMeshes.sphere(texture, center, radius, RINGS, 0.0D, 1.0D).segments(Math.max(24, Math.min(64, tiles * 6)))
                .repeat(tiles).rows(0.0D, tiles * 0.5D).fades(POLE_FADES);
    }

    /** The upper half of a sphere standing on {@code center}, tiled at world texel size and fading out at its crown. */
    static WorldMeshes.Mesh dome(Id texture, Vec3 center, double radius) {
        int tiles = tiles(radius);
        int rings = RINGS / 2;
        double[] fades = new double[rings + 1];
        for (int ring = 0; ring <= rings; ring++) {
            fades[ring] = Math.min(1.0D, ring / 3.0D);
        }
        return WorldMeshes.sphere(texture, center, radius, rings, 0.0D, 0.5D).segments(Math.max(24, Math.min(64, tiles * 6)))
                .repeat(tiles).rows(0.0D, tiles * 0.25D).fades(fades);
    }

    /** A flat ring half a block wide whose outer edge lies at {@code radius}, for an 8 pixel high strip. */
    static WorldMeshes.Mesh ring(Id texture, Vec3 center, double radius) {
        return WorldMeshes.disc(texture, center, Math.max(0.05D, radius - 0.5D), radius).segments(Math.max(24, Math.min(96, tiles(radius) * 8)))
                .repeat(tiles(radius));
    }

    /** An upright hoop half a block tall round {@code center}, for an 8 pixel high strip. */
    static WorldMeshes.Mesh hoop(Id texture, Vec3 center, double radius) {
        return WorldMeshes.band(texture, center, radius, -0.25D, 0.25D).segments(Math.max(24, Math.min(96, tiles(radius) * 8)))
                .repeat(tiles(radius));
    }

    /** Smooth 0 to 1 over 0 to 1. */
    static double ease(double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        return t * t * (3.0D - 2.0D * t);
    }

    private static double[] poleFades() {
        double[] fades = new double[RINGS + 1];
        for (int ring = 0; ring <= RINGS; ring++) {
            double fromPole = Math.min(ring, RINGS - ring) / 3.0D;
            fades[ring] = Math.min(1.0D, fromPole);
        }
        return fades;
    }
}
