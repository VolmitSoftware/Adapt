package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int FIELD_TICKS = 60;

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
        private double density = 1.0D;
        private Vec3 look = new Vec3(0.0D, -0.8D, 0.6D);

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
        }

        @Override
        public boolean known(Id particle) {
            return true;
        }

        @Override
        public double density() {
            return density;
        }

        @Override
        public Vec3 motion(int entityId) {
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return look;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }
    }

    private static final Id RIBS = Id.adapt("textures/fx/hour_ribs.png");
    private static final double RADIUS = 3.0D;

    private static Recorder hour(int age, double density) {
        Recorder recorder = new Recorder();
        recorder.density = density;
        FxArgs args = FxArgs.builder().number("radius", RADIUS).integer("ticks", FIELD_TICKS).build();
        NetherCues.witheringHour(new CueKit(recorder, age, 1, true, ANCHOR, args, 7, Id.adapt("nether"), new Random(age)));
        return recorder;
    }

    /** The quads the look's surfaces draw at {@code age}, by texture, with the field's foot at the origin. */
    private static List<WorldMeshes.Batch> surfaces(int age) {
        WorldMeshes.clear();
        List<WorldMeshes.Mesh> meshes = hour(age, 1.0D).meshes;
        for (int index = 0; index < meshes.size(); index++) {
            WorldMeshes.show(index, meshes.get(index));
        }
        List<WorldMeshes.Batch> frame = WorldMeshes.frame(ANCHOR.x(), ANCHOR.y(), ANCHOR.z(), 1.0F);
        WorldMeshes.clear();
        return frame;
    }

    private static WorldMeshes.Batch ribs(int age) {
        for (WorldMeshes.Batch batch : surfaces(age)) {
            if (batch.texture().equals(RIBS)) {
                return batch;
            }
        }
        return null;
    }

    /** The strongest alpha of the rib cage at {@code age}, 0 when it is not drawn. */
    private static int ribAlpha(int age) {
        WorldMeshes.Batch ribs = ribs(age);
        int alpha = 0;
        if (ribs != null) {
            for (int color : ribs.colors()) {
                alpha = Math.max(alpha, color >>> 24);
            }
        }
        return alpha;
    }

    /** Which hours of the cage stand at {@code age}, in order from the first root; a vertex on an hour's edge counts for neither. */
    private static boolean[] hoursStanding(int age) {
        boolean[] standing = new boolean[NetherCues.HOUR_MARKS];
        WorldMeshes.Batch ribs = ribs(age);
        if (ribs == null) {
            return standing;
        }
        float[] vertices = BatchPoints.fromCamera(ribs, ANCHOR.x(), ANCHOR.y(), ANCHOR.z());
        for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
            double x = vertices[vertex * WorldMeshes.STRIDE];
            double y = vertices[vertex * WorldMeshes.STRIDE + 1];
            double z = vertices[vertex * WorldMeshes.STRIDE + 2];
            if (y < 1.0D || y > 2.5D) {
                continue;
            }
            double sunwise = (Math.toDegrees(Math.atan2(z, x)) + 360.0D) % 360.0D;
            double within = sunwise % 30.0D;
            if (within > 1.0D && within < 29.0D) {
                standing[(int) (sunwise / 30.0D)] = true;
            }
        }
        return standing;
    }

    private static int particles(int from, int until, double density) {
        int total = 0;
        for (int age = from; age < until; age++) {
            total += hour(age, density).drawn.size();
        }
        return total;
    }

    @Test
    void witheringHourFadesInHoldsAndFadesOut() {
        int opening = ribAlpha(0);
        int held = ribAlpha(24);
        int closing = ribAlpha(FIELD_TICKS - NetherCues.HOUR_TAIL - 2);
        assertTrue(opening > 0);
        assertTrue(opening < held, "the cage is fainter on its first tick than in the hold");
        assertEquals(255, held);
        assertTrue(closing > 0 && closing < held, "the cage is fainter on its last ticks than in the hold");
    }

    @Test
    void witheringHourStopsDrawingBeforeTheFieldEnds() {
        for (int age = FIELD_TICKS - NetherCues.HOUR_TAIL; age < FIELD_TICKS + 5; age++) {
            Recorder look = hour(age, 1.0D);
            assertTrue(look.drawn.isEmpty() && look.meshes.isEmpty(), "tick " + age);
        }
    }

    @Test
    void witheringHourDrawsItsCageEveryTickOfTheHold() {
        for (int age = NetherCues.HOUR_IN; age < FIELD_TICKS - NetherCues.HOUR_TAIL - NetherCues.HOUR_OUT; age++) {
            assertEquals(255, ribAlpha(age), "tick " + age);
        }
    }

    @Test
    void witheringHourScalesItsMotesNotItsCageWithTheParticleSetting() {
        assertTrue(particles(0, FIELD_TICKS, 0.25D) < particles(0, FIELD_TICKS, 1.0D));
        assertEquals(hour(20, 1.0D).meshes.size(), hour(20, 0.25D).meshes.size());
        int expired = (int) (NetherCues.hourSwept(20, FIELD_TICKS) * NetherCues.HOUR_MARKS);
        assertEquals(NetherCues.HOUR_MARKS - expired, hour(20, 0.25D).meshes.size());
    }

    @Test
    void witheringHourStaysInsideTheField() {
        for (int age = 0; age < FIELD_TICKS; age++) {
            for (Drawn drawn : hour(age, 1.0D).drawn) {
                assertTrue(drawn.at().subtract(ANCHOR).length() <= RADIUS + 0.61D, "tick " + age);
                assertTrue(drawn.at().y() >= ANCHOR.y());
            }
            for (WorldMeshes.Batch batch : surfaces(age)) {
                float[] vertices = BatchPoints.fromCamera(batch, ANCHOR.x(), ANCHOR.y(), ANCHOR.z());
                for (int vertex = 0; vertex < vertices.length / WorldMeshes.STRIDE; vertex++) {
                    double x = vertices[vertex * WorldMeshes.STRIDE];
                    double y = vertices[vertex * WorldMeshes.STRIDE + 1];
                    double z = vertices[vertex * WorldMeshes.STRIDE + 2];
                    assertTrue(Math.sqrt(x * x + y * y + z * z) <= RADIUS + 0.61D, "tick " + age);
                    assertTrue(y >= -1.0E-4D, "tick " + age);
                }
            }
        }
    }

    @Test
    void witheringHourOpensWithAllTwelveHours() {
        boolean[] standing = hoursStanding(NetherCues.HOUR_IN);
        for (int hour = 0; hour < NetherCues.HOUR_MARKS; hour++) {
            assertTrue(standing[hour], "rib " + hour);
        }
    }

    @Test
    void witheringHourLosesRootsInOrder() {
        int half = NetherCues.HOUR_IN + (FIELD_TICKS - NetherCues.HOUR_TAIL - NetherCues.HOUR_IN) / 2;
        boolean[] standing = hoursStanding(half);
        for (int hour = 0; hour < NetherCues.HOUR_MARKS; hour++) {
            assertEquals(hour >= NetherCues.HOUR_MARKS / 2, standing[hour], "rib " + hour);
        }
    }

    @Test
    void witheringHourKeepsItsLastHourUntilTheLookStops() {
        for (int age = FIELD_TICKS - NetherCues.HOUR_TAIL - 3; age < FIELD_TICKS - NetherCues.HOUR_TAIL; age++) {
            boolean[] standing = hoursStanding(age);
            for (int hour = 0; hour < NetherCues.HOUR_MARKS; hour++) {
                assertEquals(hour == NetherCues.HOUR_MARKS - 1, standing[hour], "tick " + age + " rib " + hour);
            }
        }
    }

    private static Recorder drawn(java.util.function.Consumer<CueKit> look, int age, FxArgs args) {
        Recorder recorder = new Recorder();
        look.accept(new CueKit(recorder, age, 1, true, ANCHOR, args, 7, Id.adapt("nether"), new Random(age)));
        return recorder;
    }

    @Test
    void aHeldCreatureCarriesAStillFlameAtItsFeet() {
        FxArgs args = FxArgs.builder().flag("member", true).integer("ticks", 40).build();
        Recorder held = drawn(NetherCues::witheringHour, 10, args);
        assertTrue(!held.meshes.isEmpty(), "soul flame at the feet");
    }

    @Test
    void quickenedFlameRushesUpAndEndsInEmbers() {
        FxArgs args = FxArgs.builder().number("damage", 12.0D).build();
        assertTrue(!drawn(NetherPairCuesF::quickenedFlame, 1, args).meshes.isEmpty(), "flames and the clock ring");
        Recorder burst = drawn(NetherPairCuesF::quickenedFlame, 5, args);
        assertTrue(burst.drawn.stream().anyMatch((Drawn d) -> d.at().y() > ANCHOR.y()), "embers leave the chest");
    }

    @Test
    void borrowedHeatPuffsAshAtTheOwnerWhenThePayerIsOutOfSight() {
        Recorder puff = drawn(NetherPairCuesF::borrowedHeat, 0, FxArgs.EMPTY);
        assertTrue(!puff.drawn.isEmpty() && puff.meshes.isEmpty());
    }
}
