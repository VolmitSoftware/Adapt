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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Axes swing, sunder and pair cues: where they draw, for how long and what they play. */
class AxesPairCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int GROUND_CELL = 63;

    private record Vertex(Vec3 at, int alpha, int rgb) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final boolean firstPerson;
        private final List<String> sounds = new ArrayList<>();

        private Recorder(boolean firstPerson) {
            this.firstPerson = firstPerson;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound.toString());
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
            return firstPerson;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, FEET, args, -1, Id.adapt("axes"), new Random(5));
    }

    private static List<Vertex> drawn(Runnable draw) {
        WorldMeshes.clear();
        draw.run();
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF));
            }
        }
        return points;
    }

    private static FxArgs swing() {
        return FxArgs.builder().number("yaw", 0.0D).number("span", 90.0D).number("reach", 4.0D).integer("hits", 2).build();
    }

    @Test
    void theCleaveBandIsGoneByTickFourInFirstPersonButLingersForOthers() {
        assertTrue(steel(drawn(() -> AxesCues.cleave(kit(new Recorder(true), 1, 17, swing())))) > 0);
        assertEquals(0, steel(drawn(() -> AxesCues.cleave(kit(new Recorder(true), 4, 17, swing())))));
        assertTrue(steel(drawn(() -> AxesCues.cleave(kit(new Recorder(false), 5, 17, swing())))) > 0);
    }

    private static long steel(List<Vertex> points) {
        return points.stream().filter((Vertex point) -> point.rgb() == AxesArt.STEEL && point.alpha() > 0).count();
    }

    @Test
    void theCleaveReachesTheFarthestMobItWasSent() {
        List<Vertex> band = drawn(() -> AxesCues.cleave(kit(new Recorder(false), 1, 17, swing())));
        double farthest = 0.0D;
        for (Vertex point : band) {
            farthest = Math.max(farthest, Math.hypot(point.at().x() - FEET.x(), point.at().z() - FEET.z()));
        }
        assertTrue(farthest > 3.5D && farthest < 4.6D, "farthest " + farthest);
    }

    private static List<Vertex> bloodUp(boolean firstPerson, int stacks, int age) {
        FxArgs args = FxArgs.builder().integer("stacks", stacks).integer("cap", 10).build();
        return drawn(() -> AxesHunterPairCues.bloodUp(kit(new Recorder(firstPerson), age, AxesHunterPairCues.BLOOD_UP_TICKS, args)));
    }

    private static double reach(List<Vertex> ring) {
        return ring.stream().mapToDouble((Vertex point) -> point.at().distance(FEET)).max().orElseThrow();
    }

    @Test
    void theBloodUpRingClosesRoundTheHandAndWidensWithTheStacks() {
        List<Vertex> first = bloodUp(false, 1, 4);
        List<Vertex> full = bloodUp(false, 10, 4);

        assertEquals(0.186D + 0.035D, reach(first), 0.01D);
        assertEquals(0.42D + 0.035D, reach(full), 0.01D);
        for (int quarter = 0; quarter < 4; quarter++) {
            Vec3 way = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), quarter * 90.0D);
            Vec3 upright = new Vec3(way.x(), way.z(), 0.0D);
            assertTrue(full.stream().anyMatch((Vertex point) -> point.at().subtract(FEET).dot(upright) > 0.4D), "open toward " + upright);
        }
    }

    @Test
    void theBloodUpRingIsNearlyGoneAtItsLastTickAndSmallerInOwnEyes() {
        int strong = bloodUp(false, 10, 4).getFirst().alpha();
        int last = bloodUp(false, 10, AxesHunterPairCues.BLOOD_UP_TICKS - 1).getFirst().alpha();
        assertTrue(last < strong * 0.3D, strong + " then " + last);

        List<Vertex> own = bloodUp(true, 10, 4);
        double low = own.stream().mapToDouble((Vertex point) -> point.at().y()).min().orElseThrow();
        double high = own.stream().mapToDouble((Vertex point) -> point.at().y()).max().orElseThrow();
        assertEquals(2.0D * (0.252D + 0.02D), high - low, 0.01D);
        assertTrue(low > FEET.y() - 0.05D, "under the hand: " + low);
    }

    @Test
    void theSunderingArcSoundsOnceAtItsFirstTick() {
        Recorder first = new Recorder(false);
        AxesCues.sunderingArc(kit(first, 0, 7, swing()));
        Recorder later = new Recorder(false);
        AxesCues.sunderingArc(kit(later, 1, 7, swing()));

        assertEquals(List.of("minecraft:entity.player.attack.sweep", "minecraft:item.axe.scrape"), first.sounds);
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void theGrowthRingDrawsNoGreen() {
        List<Vertex> ring = drawn(() -> AxesPairCues.growthRing(kit(new Recorder(false), 3, 17, FxArgs.EMPTY)));
        assertFalse(ring.isEmpty());
        assertTrue(ring.stream().noneMatch((Vertex point) -> {
            int r = point.rgb() >> 16 & 0xFF;
            int g = point.rgb() >> 8 & 0xFF;
            int b = point.rgb() & 0xFF;
            return g > r + 20 && g > b + 20;
        }));
    }

    @Test
    void firstPersonBonePlatesStayLowAndOffTheView() {
        CueKit start = kit(new Recorder(true), 0, 12, FxArgs.EMPTY);
        Vec3 from = FEET.add(0.0D, 1.0D, 2.5D);
        Vec3 off = start.handSide(false);
        Vec3 ahead = new Vec3(0.0D, 0.0D, 1.0D);
        double eye = FEET.y() + 1.62D;
        for (int age = 0; age <= 6; age++) {
            CueKit k = kit(new Recorder(true), age, 12, FxArgs.EMPTY);
            for (int index = 0; index < 3; index++) {
                Vec3 at = AxesPairCues.bonePlateAt(k, from, off, ahead, true, index);
                assertTrue(at.y() < eye - 0.5D, "tick " + age + " plate " + index + " at " + at);
            }
        }
    }

    @Test
    void sunderGougesShowOneGroovePerStackUpToFour() {
        int two = gougeVertices(2);
        int four = gougeVertices(4);

        assertTrue(two > 0);
        assertEquals(2 * two, four);
        assertEquals(four, gougeVertices(9));
    }

    private static int gougeVertices(int stacks) {
        FxArgs args = FxArgs.builder().integer("stacks", stacks).number("height", 1.8D).number("width", 0.6D)
                .integer("grew", 0).build();
        return drawn(() -> AxesHitCues.sunderGouges(kit(new Recorder(false), 5, 1, args))).size();
    }
}
