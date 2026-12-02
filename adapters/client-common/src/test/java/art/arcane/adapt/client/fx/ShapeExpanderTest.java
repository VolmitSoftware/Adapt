package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeExpanderTest {
    private static final ParticleSpec CRIT = ParticleSpec.of(Id.minecraft("crit"));
    private static final Vec3 AT = new Vec3(10, 64, -5);

    private static List<double[]> expand(FxShape shape, double scale) {
        List<double[]> points = new ArrayList<>();
        ShapeExpander.expand(shape, AT, scale, new Random(1L),
                (double x, double y, double z, double vx, double vy, double vz) -> points.add(new double[]{x, y, z}));
        return points;
    }

    @Test
    void ringPointsLieOnTheRadiusAtFullDensity() {
        List<double[]> points = expand(new FxShape.Ring(CRIT, 2.0D, 24, 0.5D), 1.0D);

        assertEquals(24, points.size());
        for (double[] point : points) {
            assertEquals(2.0D, Math.hypot(point[0] - AT.x(), point[2] - AT.z()), 1.0E-9D);
            assertEquals(AT.y() + 0.5D, point[1], 1.0E-9D);
        }
    }

    @Test
    void densityScalesCountsWithinTheCap() {
        assertEquals(12, expand(new FxShape.Ring(CRIT, 1.0D, 24, 0), 0.5D).size());
        assertEquals(48, expand(new FxShape.Ring(CRIT, 1.0D, 24, 0), 2.0D).size());
        assertEquals(ShapeExpander.MAX_POINTS, expand(new FxShape.Burst(CRIT, 10_000, 0.1D), 2.0D).size());
        assertEquals(1, expand(new FxShape.Burst(CRIT, 1, 0.1D), 0.5D).size());
    }

    @Test
    void lineRunsFromTheAnchorToItsRelativeTarget() {
        List<double[]> points = expand(new FxShape.Line(CRIT, 4.0D, 0.0D, 0.0D, 5), 1.0D);

        assertEquals(AT.x(), points.get(0)[0], 1.0E-9D);
        assertEquals(AT.x() + 4.0D, points.get(4)[0], 1.0E-9D);
    }

    @Test
    void domeStaysOnTheUpperHemisphere() {
        for (double[] point : expand(new FxShape.Dome(CRIT, 3.0D, 48), 1.0D)) {
            assertTrue(point[1] >= AT.y() - 1.0E-9D);
            double distance = Math.sqrt(Math.pow(point[0] - AT.x(), 2) + Math.pow(point[1] - AT.y(), 2) + Math.pow(point[2] - AT.z(), 2));
            assertEquals(3.0D, distance, 1.0E-9D);
        }
    }

    @Test
    void trailEndsAtItsLength() {
        List<double[]> points = expand(new FxShape.Trail(CRIT, 0.0D, 2.0D, 0.0D, 3.0D, 6), 1.0D);

        assertEquals(6, points.size());
        assertEquals(AT.y() + 3.0D, points.get(5)[1], 1.0E-9D);
    }

    @Test
    void orbitKeepsItsArmsWhateverTheDensity() {
        assertEquals(3, expand(new FxShape.Orbit(CRIT, 3, 1.0D, 0.0D, 0.0D), 0.5D).size());
    }
}
