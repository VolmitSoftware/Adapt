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

class HunterHerbalismCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private static final class Recorder implements CueKit.Sink {
        private final List<Vec3> points = new ArrayList<>();
        private final List<Integer> drawnTicks = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private int tick;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", mesh);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                    points.add(new Vec3(vertices[at], vertices[at + 1], vertices[at + 2]));
                }
                drawnTicks.add(tick);
            }
            WorldMeshes.clear();
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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

    private static Recorder run(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, 7, Id.adapt("hunter"), new Random(3)));
        }
        return sink;
    }

    @Test
    void swarmCallStreamsPollenFromThePlantTowardTheAttacker() {
        FxArgs args = FxArgs.builder().vector("to", ANCHOR.add(0.0D, 1.0D, 4.0D)).integer("bees", 3).build();

        Recorder seen = run(HunterHerbalismCues::swarmCall, HunterHerbalismCues.SWARM_TICKS, args);

        assertFalse(seen.points.isEmpty());
        double farthest = seen.points.stream().mapToDouble((Vec3 point) -> point.z() - ANCHOR.z()).max().orElse(0.0D);
        assertTrue(farthest > 3.0D, "reaches the attacker " + farthest);
        assertEquals(List.of(Id.minecraft("entity.bee.loop_aggressive")), seen.sounds);
    }

    @Test
    void moreBeesDrawMoreStreams() {
        FxArgs one = FxArgs.builder().vector("to", ANCHOR.add(0.0D, 1.0D, 4.0D)).integer("bees", 1).build();
        FxArgs three = FxArgs.builder().vector("to", ANCHOR.add(0.0D, 1.0D, 4.0D)).integer("bees", 3).build();

        Recorder few = run(HunterHerbalismCues::swarmCall, HunterHerbalismCues.SWARM_TICKS, one);
        Recorder many = run(HunterHerbalismCues::swarmCall, HunterHerbalismCues.SWARM_TICKS, three);

        assertTrue(many.points.size() > few.points.size());
    }

    @Test
    void brambleGroundCurlsRootsUpTheLegsAndSinksThemWhenTheHoldEnds() {
        FxArgs args = FxArgs.builder().integer("ticks", 30).build();

        Recorder seen = run(HunterHerbalismCues::brambleGround, 30, args);

        double top = seen.points.stream().mapToDouble((Vec3 point) -> point.y() - ANCHOR.y()).max().orElse(0.0D);
        assertTrue(top > 0.5D && top < 1.2D, "root height " + top);
        int lastDrawn = seen.drawnTicks.stream().mapToInt(Integer::intValue).max().orElse(0);
        assertTrue(lastDrawn >= 25, "still standing near the end " + lastDrawn);
        assertEquals(List.of(Id.minecraft("block.roots.place"), Id.minecraft("block.sweet_berry_bush.pick_berries")), seen.sounds);
    }

    @Test
    void huntersLarderSendsHeartsUpWithTheBite() {
        FxArgs args = FxArgs.builder().number("heal", 6.0D).build();

        Recorder seen = run(HunterHerbalismCues::huntersLarder, HunterHerbalismCues.BITE_TICKS, args);

        assertEquals(List.of(Id.minecraft("heart"), Id.minecraft("heart"), Id.minecraft("heart")),
                seen.particles.stream().map(ParticleSpec::type).toList());
        assertEquals(List.of(Id.minecraft("entity.generic.eat"), Id.minecraft("entity.player.burp")), seen.sounds);
    }
}
