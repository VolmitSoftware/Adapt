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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Blocking leading Rift: the Displacer Bash and Interdiction cues. */
class BlockingRiftCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    @Test
    void displacerBashOpensARiftWhereTheMobLeftAndWhereItLands() {
        Recorder sink = new Recorder();
        Vec3 to = ANCHOR.add(0, 0, 8);
        play(sink, 12, FxArgs.builder().vector("to", to).vector("shield", ANCHOR.add(0, 1, -1.5D)).number("tall", 1.95D).build(),
                BlockingPairCuesB::displacerBash, (age, k, points) -> {
                    if (age == 2) {
                        assertTrue(points.stream().anyMatch(p -> p.distance(ANCHOR.add(0, 1, 0)) < 1.5D));
                        assertTrue(points.stream().anyMatch(p -> p.distance(to.add(0, 1, 0)) < 1.5D));
                    }
                });
        assertTrue(sink.heard("minecraft:entity.enderman.teleport", 0));
    }

    @Test
    void interdictionLaysARingAtItsRadiusAndAFailedTeleportSnapsShut() {
        Recorder sink = new Recorder();
        play(sink, 10, FxArgs.builder().number("radius", 12D).build(), BlockingPairCuesB::interdiction, (age, k, points) -> {
            if (age == 4) {
                assertTrue(points.stream().anyMatch(p -> Math.abs(Math.hypot(p.x() - ANCHOR.x(), p.z() - ANCHOR.z()) - 12D) < 0.2D));
            }
        });
        Recorder fail = new Recorder();
        play(fail, 10, FxArgs.builder().flag("fail", true).number("tall", 2.9D).build(), BlockingPairCuesB::interdiction,
                (age, k, points) -> {
                    if (age == 1) {
                        assertFalse(points.isEmpty());
                    }
                });
        assertTrue(fail.heard("minecraft:block.respawn_anchor.deplete", 0));
    }

    private record Heard(String sound, Vec3 at, int tick) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Heard> heard = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private int particles;
        private int tick;
        private boolean firstPerson;
        private boolean self;
        private UUID selfEntity;
        private CueKit.Camera camera;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            heard.add(new Heard(sound.toString(), at, tick));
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
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public boolean self(int entityId) {
            return self;
        }

        @Override
        public boolean self(UUID entity) {
            return entity.equals(selfEntity);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.show(key, frames.apply(0));
        }

        boolean heard(String sound) {
            return heard.stream().anyMatch(h -> h.sound().equals(sound));
        }

        boolean heard(String sound, int at) {
            return heard.stream().anyMatch(h -> h.sound().equals(sound) && h.tick() == at);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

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

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("blocking"), new Random(5));
    }

    /** Runs {@code drawing} for every tick, clearing meshes between ticks, and hands each tick's vertices to {@code check}. */
    private static void play(Recorder sink, int lifetime, FxArgs args, CueSet.Drawing drawing, TickCheck check) {
        for (int age = 0; age < lifetime; age++) {
            WorldMeshes.clear();
            sink.tick = age;
            CueKit k = kit(sink, age, lifetime, args);
            drawing.draw(k);
            check.at(age, k, vertices());
        }
    }

    @FunctionalInterface
    private interface TickCheck {
        void at(int age, CueKit k, List<Vec3> points);
    }
}
