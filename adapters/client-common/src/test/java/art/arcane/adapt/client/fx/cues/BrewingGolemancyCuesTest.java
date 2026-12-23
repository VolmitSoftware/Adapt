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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BrewingGolemancyCuesTest {
    private static final Vec3 SHOULDER = new Vec3(10.0D, 66.0D, 10.0D);
    private static final Vec3 FLIGHT = new Vec3(4.0D, -1.6D, 2.0D);
    private static final int LIFE = 14;

    private static final class Recorder implements CueKit.Sink {
        /** The ring round the golem comes first in every tick, the bottle second. */
        private final Map<Integer, List<WorldMeshes.Mesh>> meshes = new HashMap<>();
        private final List<Id> sounds = new ArrayList<>();
        private int particles;
        private int tick;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.computeIfAbsent(tick, (Integer ignored) -> new ArrayList<>()).add(mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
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
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder flask(FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < LIFE; age++) {
            sink.tick = age;
            BrewingGolemancyCues.flaskBearer(new CueKit(sink, age, LIFE, false, SHOULDER, args, -1, Id.adapt("brewing"), new Random(3)));
        }
        return sink;
    }

    /** Checks that the bottle at {@code age} stands on {@code foot} and is {@code radius} wide to each side. */
    private static void standsAt(Recorder sink, int age, Vec3 foot, double radius) {
        WorldMeshes.clear();
        WorldMeshes.show("bottle", sink.meshes.get(age).get(1));
        double low = Double.MAX_VALUE;
        double reach = 0.0D;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                low = Math.min(low, v[at + 1]);
                reach = Math.max(reach, Math.hypot(v[at] - foot.x(), v[at + 2] - foot.z()));
            }
        }
        assertEquals(foot.y(), low, 0.001D, "age " + age);
        assertEquals(radius, reach, 0.001D, "age " + age);
    }

    @Test
    void aThrownBottleFliesInAnArcToItsTargetWhereTheServerDrawsNone() {
        Recorder thrown = flask(FxArgs.builder().text("kind", "throw").vector("flight", FLIGHT).build());
        standsAt(thrown, 4, SHOULDER.add(FLIGHT.multiply(0.5D)).add(0.0D, 0.8D, 0.0D), 0.13D);
        standsAt(thrown, 8, SHOULDER.add(FLIGHT.multiply(0.9D)).add(0.0D, 0.288D, 0.0D), 0.13D);
        for (int age = 0; age < LIFE; age++) {
            assertEquals(age < 9 ? 2 : 1, thrown.meshes.get(age).size(), "age " + age);
        }
        assertEquals(0, thrown.particles);
        assertEquals(List.of(Id.minecraft("entity.witch.throw")), thrown.sounds);
    }

    @Test
    void aThrowWithoutAWayAndALoadedBottleAreDrawnAtTheGolem() {
        Recorder thrown = flask(FxArgs.builder().text("kind", "throw").build());
        standsAt(thrown, 4, SHOULDER.add(0.125D, 0.5625D, 0.0D), 0.07D);
        Recorder loaded = flask(FxArgs.builder().text("kind", "load").build());
        standsAt(loaded, 4, SHOULDER.add(0.0D, 0.3375D, 0.0D), 0.07D);
        assertEquals(List.of(Id.minecraft("item.bottle.fill")), loaded.sounds);
    }
}
