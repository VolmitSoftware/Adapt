package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Turns a shape frame into particles on this client, at the density the player chose, in the owning skill's palette. */
public final class ShapeExpander {
    /** Most particles one shape spawns, whatever its count and the density. */
    public static final int MAX_POINTS = 512;
    private static final double TWO_PI = Math.PI * 2.0D;
    private static final int HELIX_REVOLUTIONS = 2;

    /** How many particles a shape spawns against what the server asked for. */
    public enum Density {
        LOW(0.5D), NORMAL(1.0D), HIGH(2.0D);

        private final double scale;

        Density(double scale) {
            this.scale = scale;
        }

        public double scale() {
            return scale;
        }
    }

    /** Receives each particle of an expanded shape. */
    public interface Sink {
        void particle(double x, double y, double z, double vx, double vy, double vz);
    }

    private static volatile Density density = Density.NORMAL;

    private ShapeExpander() {
    }

    public static Density density() {
        return density;
    }

    public static void density(Density chosen) {
        density = Objects.requireNonNull(chosen, "chosen");
    }

    /** Draws a frame from the server in the world. */
    public static void play(FxFrame.Shape frame) {
        if (!ClientFx.inWorld()) {
            return;
        }
        ParticleSpec spec = Palette.resolve(frame.skill(), frame.partner(), frame.shape().particle(),
                frame.color() == FxFrame.NO_COLOR ? null : Rgb.of(frame.color()));
        boolean forced = frame.forced();
        expand(frame.shape(), frame.at(), density.scale(), ThreadLocalRandom.current(),
                (double x, double y, double z, double vx, double vy, double vz) -> ClientFx.particle(spec, forced, x, y, z, vx, vy, vz));
    }

    /** Expands {@code shape} anchored at {@code at}; offsets in the shape are relative to the anchor. */
    public static void expand(FxShape shape, Vec3 at, double scale, Random random, Sink sink) {
        double x = at.x();
        double y = at.y();
        double z = at.z();
        if (shape instanceof FxShape.Point point) {
            int count = scaled(point.count(), scale);
            double px = x + point.ox();
            double py = y + point.oy();
            double pz = z + point.oz();
            if (point.count() <= 0) {
                sink.particle(px, py, pz, 0, 0, 0);
                return;
            }
            for (int k = 0; k < count; k++) {
                sink.particle(px + random.nextGaussian() * point.spread(), py + random.nextGaussian() * point.spread(),
                        pz + random.nextGaussian() * point.spread(), random.nextGaussian() * point.speed(),
                        random.nextGaussian() * point.speed(), random.nextGaussian() * point.speed());
            }
        } else if (shape instanceof FxShape.Ring ring) {
            int count = scaled(ring.points(), scale);
            for (int k = 0; k < count; k++) {
                double angle = TWO_PI * k / count;
                sink.particle(x + Math.cos(angle) * ring.radius(), y + ring.yOffset(), z + Math.sin(angle) * ring.radius(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Arc arc) {
            int count = scaled(arc.points(), scale);
            for (int k = 0; k < count; k++) {
                double fraction = count == 1 ? 0.5D : (double) k / (count - 1);
                double angle = arc.yawRadians() + fraction * arc.spanRadians();
                sink.particle(x + Math.cos(angle) * arc.radius(), y + arc.yOffset(), z + Math.sin(angle) * arc.radius(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Helix helix) {
            int count = scaled(helix.points(), scale);
            for (int k = 0; k < count; k++) {
                double t = count == 1 ? 0.5D : (double) k / (count - 1);
                double angle = helix.phaseRadians() + TWO_PI * HELIX_REVOLUTIONS * k / count;
                sink.particle(x + Math.cos(angle) * helix.radius(), y + t * helix.height(), z + Math.sin(angle) * helix.radius(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Orbit orbit) {
            int arms = Math.min(MAX_POINTS, Math.max(0, orbit.arms()));
            for (int k = 0; k < arms; k++) {
                double angle = orbit.angleRadians() + TWO_PI * k / arms;
                sink.particle(x + Math.cos(angle) * orbit.radius(), y + orbit.yOffset(), z + Math.sin(angle) * orbit.radius(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Line line) {
            int count = scaled(line.points(), scale);
            for (int k = 0; k < count; k++) {
                double t = count == 1 ? 0.5D : (double) k / (count - 1);
                sink.particle(x + line.tx() * t, y + line.ty() * t, z + line.tz() * t, 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Burst burst) {
            int count = scaled(burst.count(), scale);
            for (int k = 0; k < count; k++) {
                sink.particle(x + random.nextGaussian() * burst.spread(), y + random.nextGaussian() * burst.spread(),
                        z + random.nextGaussian() * burst.spread(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Column column) {
            int count = scaled(column.count(), scale);
            for (int k = 0; k < count; k++) {
                double t = count == 1 ? 0.5D : (double) k / (count - 1);
                sink.particle(x, y + t * column.height(), z, 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Dome dome) {
            int count = scaled(dome.points(), scale);
            double golden = Math.PI * (3.0D - Math.sqrt(5.0D));
            for (int k = 0; k < count; k++) {
                double vertical = count == 1 ? 1.0D : (double) k / (count - 1);
                double ringRadius = Math.sqrt(Math.max(0.0D, 1.0D - vertical * vertical));
                double angle = golden * k;
                sink.particle(x + Math.cos(angle) * ringRadius * dome.radius(), y + vertical * dome.radius(),
                        z + Math.sin(angle) * ringRadius * dome.radius(), 0, 0, 0);
            }
        } else if (shape instanceof FxShape.Trail trail) {
            double lengthSq = trail.dirX() * trail.dirX() + trail.dirY() * trail.dirY() + trail.dirZ() * trail.dirZ();
            if (lengthSq < 1.0E-9D) {
                return;
            }
            double unit = trail.length() / Math.sqrt(lengthSq);
            int count = scaled(trail.points(), scale);
            for (int k = 0; k < count; k++) {
                double t = (double) (k + 1) / count;
                sink.particle(x + trail.dirX() * unit * t, y + trail.dirY() * unit * t, z + trail.dirZ() * unit * t, 0, 0, 0);
            }
        }
    }

    static int scaled(int requested, double scale) {
        if (requested <= 0) {
            return 0;
        }
        return (int) Math.min(MAX_POINTS, Math.max(1L, Math.round(requested * scale)));
    }
}
