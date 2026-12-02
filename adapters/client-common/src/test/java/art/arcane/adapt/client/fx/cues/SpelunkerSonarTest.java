package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpelunkerSonarTest {
    private static final Vec3 ORIGIN = new Vec3(0.5D, 64.0D, 0.5D);
    /** A flat floor: everything below y 64 is rock. */
    private static final SpelunkerSonar.Rock FLOOR = (int x, int y, int z) -> y < 64;

    private static final class Recorder implements CueKit.Sink {
        private final List<Vec3> drawn = new ArrayList<>();
        private final List<Vec3> lengths = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final boolean sprites;

        private Recorder() {
            this(true);
        }

        private Recorder(boolean sprites) {
            this.sprites = sprites;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Vec3(x, y, z));
            lengths.add(new Vec3(vx, vy, vz));
        }

        @Override
        public boolean oriented(Id particle) {
            return sprites;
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

    private static Recorder tick(int age, double radius) {
        return tick(age, radius, new Recorder());
    }

    private static Recorder tick(int age, double radius, Recorder sink) {
        FxArgs args = FxArgs.builder().number("radius", radius).number("speed", 0.8D).build();
        SpelunkerSonar.draw(new CueKit(sink, age, SpelunkerSonar.LIFETIME, false, ORIGIN, args, -1, Id.adapt("excavation"),
                new Random(11L + age)), FLOOR);
        return sink;
    }

    @Test
    void theShellLightsTheFloorOnEveryTickOfItsTravel() {
        for (int age = 2; age < 20; age++) {
            Recorder sink = tick(age, 16.0D);
            assertFalse(sink.drawn.isEmpty(), "no streaks at tick " + age);
            assertTrue(sink.drawn.size() <= SpelunkerSonar.MAX_STREAKS * 2);
            for (int streak = 0; streak < sink.drawn.size(); streak++) {
                Vec3 middle = sink.drawn.get(streak);
                Vec3 length = sink.lengths.get(streak);
                Vec3 out = new Vec3(middle.x() - ORIGIN.x(), 0.0D, middle.z() - ORIGIN.z());
                assertTrue(out.length() <= (age + 1) * 0.8D + 0.04D, "streak ahead of the shell at tick " + age);
                assertEquals(64.04D, middle.y(), 1.0E-9D);
                assertEquals(1.0D, length.length(), 1.0E-9D);
                assertEquals(0.0D, length.y(), 1.0E-9D);
                assertEquals(0.0D, length.dot(out), 0.51D);
            }
        }
    }

    @Test
    void aClientWithoutTheStreakSpriteGetsRowsOfStillGlints() {
        Recorder sink = tick(6, 16.0D, new Recorder(false));

        assertFalse(sink.drawn.isEmpty());
        assertEquals(0, sink.drawn.size() % SpelunkerSonar.STREAK_GLINTS);
        for (Vec3 length : sink.lengths) {
            assertEquals(Vec3.ZERO, length);
        }
    }

    @Test
    void theShellStopsAtItsRadiusAndPingsOnce() {
        assertEquals(2, tick(0, 4.0D).sounds.size());
        assertTrue(tick(1, 4.0D).sounds.isEmpty());
        assertFalse(tick(4, 4.0D).drawn.isEmpty());
        assertTrue(tick(5, 4.0D).drawn.isEmpty());
        assertTrue(tick(30, 4.0D).drawn.isEmpty());
    }

    @Test
    void aShellPointLightsTheRockFaceItTravelsInto() {
        SpelunkerSonar.Rock wall = (int x, int y, int z) -> x >= 3 || y < 64;
        SpelunkerSonar.Touch lit = SpelunkerSonar.touch(ORIGIN, new Vec3(1.0D, 0.0D, 0.0D), 2.2D, wall);

        assertNotNull(lit);
        assertEquals(2.96D, lit.at().x(), 1.0E-9D);
        assertEquals(64.0D, lit.at().y(), 1.0E-9D);
        assertEquals(0.5D, lit.at().z(), 1.0E-9D);
        assertEquals(new Vec3(-1.0D, 0.0D, 0.0D), lit.normal());
    }

    @Test
    void nothingLightsInsideRockOrInOpenAir() {
        assertNull(SpelunkerSonar.touch(ORIGIN, new Vec3(0.0D, -1.0D, 0.0D), 2.0D, FLOOR));
        assertNull(SpelunkerSonar.touch(ORIGIN, new Vec3(0.0D, 1.0D, 0.0D), 5.0D, FLOOR));
    }

    @Test
    void theChargeOnlyClicks() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().flag("charge", true).build();
        for (int age = 0; age < 3; age++) {
            SpelunkerSonar.draw(new CueKit(sink, age, SpelunkerSonar.LIFETIME, false, ORIGIN, args, -1,
                    Id.adapt("excavation"), new Random(5L)), FLOOR);
        }

        assertTrue(sink.drawn.isEmpty());
        assertEquals(1, sink.sounds.size());
    }

    @Test
    void aStreakLiesOnTheFaceAcrossTheShellsTravel() {
        Vec3 floor = SpelunkerSonar.along(Vec3.UP, new Vec3(0.6D, -0.8D, 0.0D));
        assertEquals(0.0D, floor.y(), 1.0E-9D);
        assertEquals(1.0D, Math.abs(floor.z()), 1.0E-9D);

        Vec3 headOn = SpelunkerSonar.along(Vec3.UP, new Vec3(0.0D, -1.0D, 0.0D));
        assertEquals(0.0D, headOn.y(), 1.0E-9D);
        assertEquals(1.0D, headOn.length(), 1.0E-9D);
    }

    @Test
    void theBandThickensWithTheShellAndThinsOverItsLastBlocks() {
        assertTrue(SpelunkerSonar.streaks(8.0D, 32.0D, 0.8D) > SpelunkerSonar.streaks(1.6D, 32.0D, 0.8D));
        assertEquals(SpelunkerSonar.MAX_STREAKS, SpelunkerSonar.streaks(24.0D, 32.0D, 0.8D));
        int last = SpelunkerSonar.streaks(31.2D, 32.0D, 0.8D);
        int before = SpelunkerSonar.streaks(29.6D, 32.0D, 0.8D);
        assertTrue(last > 0 && last < before && before < SpelunkerSonar.MAX_STREAKS);
    }
}
