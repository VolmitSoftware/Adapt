package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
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

/** What True Pour, Slow Drip and Left Behind put in the world and play. */
class RiftBrewingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Id TEAR = Shells.texture("rift_tear");

    private static final class Recorder implements CueKit.Sink {
        private final List<Integer> tears = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<Vec3> particles = new ArrayList<>();
        private final List<Integer> tickOfTear = new ArrayList<>();
        private int tick;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            count(mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            count(frames.apply(0));
        }

        private void count(WorldMeshes.Mesh mesh) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", mesh);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                if (batch.texture().equals(TEAR)) {
                    float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                    tears.add(vertices.length / WorldMeshes.STRIDE);
                    tickOfTear.add(tick);
                }
            }
            WorldMeshes.clear();
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(new Vec3(x, y, z));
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

        @Override
        public boolean self(int entityId) {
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
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("rift"), new Random(3)));
        }
        return sink;
    }

    @Test
    void thePourTearOpensAtTheHandInSilenceAndWhereTheBottleBreaks() {
        Recorder hand = run(RiftBrewingCues::truePour, 16, FxArgs.builder().flag("hand", true).build());
        assertFalse(hand.tears.isEmpty());
        assertTrue(hand.sounds.isEmpty(), "vanilla plays the throw");

        Recorder broke = run(RiftBrewingCues::truePour, 16, FxArgs.builder().color("color", Rgb.of(0x3355FF)).build());
        assertFalse(broke.tears.isEmpty());
        assertFalse(broke.particles.isEmpty(), "the potion colour swirls out");
        assertTrue(broke.sounds.isEmpty(), "vanilla plays the break");
    }

    @Test
    void theWarningRingFadesInOverThreeTicksAndOutOverFiveAndHums() {
        Recorder sink = run(RiftBrewingCues::truePour, 16, FxArgs.builder().flag("warn", true).number("radius", 4.0D).build());
        assertFalse(sink.tears.isEmpty());
        assertEquals(1, sink.sounds.size());
        assertTrue(sink.tickOfTear.stream().anyMatch((Integer t) -> t == 0), "starts at once");
        assertTrue(sink.tickOfTear.stream().anyMatch((Integer t) -> t >= 8), "holds through the middle");
    }

    @Test
    void theDripOpensASmallTearAboveTheHeadAndLetsOneDropFall() {
        Recorder sink = run(RiftBrewingCues::slowDrip, 12, FxArgs.builder().color("color", Rgb.of(0xFFAA00)).build());
        assertFalse(sink.tears.isEmpty());
        assertFalse(sink.particles.isEmpty());
        assertTrue(sink.particles.stream().anyMatch((Vec3 p) -> p.y() > ANCHOR.y() + 1.5D));
        assertEquals(1, sink.sounds.size());
    }

    @Test
    void leftBehindHangsSwirlsAtTheDepartureAndSinksThemIntoEachTarget() {
        Recorder left = run(RiftBrewingCues::leftBehind, 14, FxArgs.builder().color("color", Rgb.of(0x44AA44)).integer("count", 3).build());
        assertFalse(left.tears.isEmpty());
        assertFalse(left.particles.isEmpty());
        assertEquals(1, left.sounds.size());

        Recorder land = run(RiftBrewingCues::leftBehind, 14, FxArgs.builder().color("color", Rgb.of(0x44AA44)).flag("land", true).build());
        assertTrue(land.tears.isEmpty());
        assertFalse(land.particles.isEmpty());
    }
}
