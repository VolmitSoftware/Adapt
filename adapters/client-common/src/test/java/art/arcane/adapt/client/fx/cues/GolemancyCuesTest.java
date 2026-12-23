package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemancyCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
        }

        @Override
        public boolean known(Id particle) {
            return true;
        }

        @Override
        public double density() {
            return 1.0D;
        }

        @Override
        public Vec3 motion(int entityId) {
            return null;
        }

        @Override
        public Vec3 look(int entityId) {
            return null;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    /** Every vertex this frame, in world space. */
    private static List<Vec3> vertices() {
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static double reach(List<Vec3> points, Vec3 center) {
        double reach = 0.0D;
        for (Vec3 point : points) {
            reach = Math.max(reach, point.distance(center));
        }
        return reach;
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("golemancy"), new Random(5));
    }

    @Test
    void nodeClaspLiesOnTheClickedFaceAndClosesInward() {
        for (Vec3 normal : List.of(new Vec3(1, 0, 0), new Vec3(0, -1, 0), new Vec3(0, 0, -1), Vec3.UP)) {
            Vec3 face = ANCHOR.subtract(normal.multiply(0.06D));
            double previous = Double.MAX_VALUE;
            for (int age = 0; age <= 4; age++) {
                WorldMeshes.clear();
                GolemancyCues.nodePlace(kit(new Recorder(), age, 8, FxArgs.builder().vector("normal", normal).build()));
                List<Vec3> points = vertices();

                assertFalse(points.isEmpty());
                for (Vec3 point : points) {
                    assertEquals(0.0D, point.subtract(face).dot(normal), 1.0E-4D);
                }
                double reach = reach(points, face);
                assertTrue(reach < previous, "age " + age);
                previous = reach;
            }
        }
    }

    @Test
    void heavyCritCutsThroughTheAnchorPlane() {
        GolemancyCues.heavyCrit(kit(new Recorder(), 0, 6, FxArgs.EMPTY));
        List<Vec3> points = vertices();

        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertEquals(ANCHOR.y(), point.y(), 1.0E-4D);
        }
    }

    @Test
    void heavyCritReachesOutOfABigBody() {
        GolemancyCues.heavyCrit(kit(new Recorder(), 4, 6, FxArgs.builder().number("width", 1.95D).build()));
        List<Vec3> points = vertices();

        assertTrue(points.stream().anyMatch((Vec3 point) -> point.subtract(ANCHOR).length() > 1.3D));
        assertTrue(points.stream().allMatch((Vec3 point) -> point.subtract(ANCHOR).length() < 1.5D));
    }

    @Test
    void shieldFlashStandsOnTheAnchorFacingTheThreatAndFadesOverItsTicks() {
        Vec3 threat = new Vec3(0.0D, 0.0D, 1.0D);
        GolemancyCues.shieldFlash(kit(new Recorder(), 0, 10, FxArgs.builder().vector("direction", threat).build()));
        List<Vec3> points = vertices();

        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(Math.abs(point.y() - ANCHOR.y()) <= 0.35D + 1.0E-4D);
            assertTrue(point.subtract(ANCHOR).z() > 0.0D);
        }
        WorldMeshes.clear();
        GolemancyCues.shieldFlash(kit(new Recorder(), 9, 10, FxArgs.builder().vector("direction", threat).build()));
        assertTrue(vertices().isEmpty());
    }

    @Test
    void frostShatterFollowsTheStruckFaceNotTheFlight() {
        Recorder sink = new Recorder();
        Vec3 flight = new Vec3(0.9D, -0.2D, 0.1D);
        Vec3 ground = Vec3.UP;
        GolemancyCues.frostShatter(kit(sink, 0, 16, FxArgs.builder().vector("direction", flight).vector("normal", ground).build()));

        int splinters = 0;
        for (Drawn drawn : sink.drawn) {
            if (drawn.spec().type().equals(Id.adapt("frost_splinter"))) {
                splinters++;
                assertTrue(drawn.velocity().y() > 0.0D);
            }
        }
        assertEquals(9, splinters);
        List<Vec3> rime = vertices();
        assertFalse(rime.isEmpty());
        for (Vec3 point : rime) {
            assertEquals(0.03D, point.y() - ANCHOR.y(), 1.0E-4D);
        }
    }

    @Test
    void frostShatterOnACreatureGuessesTheFaceAndLeavesNoRime() {
        Recorder sink = new Recorder();
        GolemancyCues.frostShatter(kit(sink, 0, 16, FxArgs.builder().vector("direction", new Vec3(0.9D, -0.2D, 0.1D)).build()));

        assertTrue(vertices().isEmpty());
        for (Drawn drawn : sink.drawn) {
            if (drawn.spec().type().equals(Id.adapt("frost_splinter"))) {
                assertTrue(drawn.velocity().x() < 0.0D);
            }
        }
    }

    @Test
    void ropeRunsFromEndToEndWithoutLeavingTheLine() {
        Vec3 from = new Vec3(0, 64, 0);
        Vec3 to = new Vec3(6, 64, 0);
        double previous = 0.0D;
        for (int age = 0; age < 9; age++) {
            WorldMeshes.clear();
            CueKit kit = kit(new Recorder(), age, 12, FxArgs.EMPTY);
            GolemArt.rope(kit::mesh, 0, 8, from, to, 0.0D, (age + 1.0D) / 9.0D, 0.03D, 0.0D, 0xFFFFFF, 1.0D);
            double reach = 0.0D;
            for (Vec3 point : vertices()) {
                assertEquals(64.0D, point.y(), 0.031D);
                assertEquals(0.0D, point.z(), 0.031D);
                assertTrue(point.x() >= -1.0E-4D && point.x() <= 6.0D + 1.0E-4D);
                reach = Math.max(reach, point.x());
            }
            assertTrue(reach > previous, "age " + age);
            previous = reach;
        }
        assertEquals(6.0D, previous, 1.0E-4D);
    }
}
