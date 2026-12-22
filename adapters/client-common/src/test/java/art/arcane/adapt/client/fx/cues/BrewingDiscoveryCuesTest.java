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
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BrewingDiscoveryCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);

    private static final class Recorder implements CueKit.Sink {
        private final List<String> sounds = new ArrayList<>();
        private final boolean self;

        private Recorder(boolean self) {
            this.self = self;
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
            return false;
        }

        @Override
        public boolean self(int entityId) {
            return self;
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

    private static List<Vec3> drawn(Recorder sink, int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        WorldMeshes.clear();
        drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, 7, Id.adapt("brewing"), new Random(3)));
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    @Test
    void theDrinkRingOpensOnTheFloorAroundTheDrinker() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0xC2FF66)).number("range", 24.0D).number("yaw", 0.0D)
                .flag("named", false).build();

        List<Vec3> points = drawn(new Recorder(false), 8, BrewingDiscoveryCues.SEERS_LIFE, args, BrewingDiscoveryCues::seersDraught);

        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(point.y() < FEET.y() + 0.5D, "ring stays on the floor: " + point);
            assertTrue(Math.hypot(point.x() - FEET.x(), point.z() - FEET.z()) <= 1.7D, "ring stays near the feet: " + point);
        }
    }

    @Test
    void theNamedNeedleShowsOnlyForTheDrinkerAndPointsAtTheStructure() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0xC2FF66)).number("range", 64.0D).number("yaw", 0.0D)
                .flag("named", true).build();
        Recorder other = new Recorder(false);

        assertTrue(drawn(other, 6, BrewingDiscoveryCues.SEERS_LIFE, args, BrewingDiscoveryCues::seersDraught).isEmpty());
        assertEquals(List.of("minecraft:block.enchantment_table.use"), drawnSounds(other, 0, args));

        List<Vec3> points = drawn(new Recorder(true), 6, BrewingDiscoveryCues.SEERS_LIFE, args, BrewingDiscoveryCues::seersDraught);
        double south = points.stream().mapToDouble((Vec3 point) -> point.z() - FEET.z()).max().orElse(0.0D);
        assertTrue(south > 0.8D, "yaw 0 points south: " + south);
    }

    @Test
    void aStudiedCreatureGetsABandAndAPageTurn() {
        FxArgs args = FxArgs.builder().number("height", 1.8D).number("radius", 0.5D).flag("studied", true).flag("page", true).build();
        Recorder sink = new Recorder(false);

        List<Vec3> points = drawn(sink, 0, BrewingDiscoveryCues.LAID_BARE_LIFE, args, BrewingDiscoveryCues::laidBare);

        assertFalse(points.isEmpty());
        assertEquals(List.of("minecraft:item.book.page_turn"), sink.sounds);
    }

    @Test
    void theEssenceRunsFromTheCreatureIntoTheBottle() {
        Vec3 creature = FEET.add(4.0D, 0.5D, 0.0D);
        FxArgs args = FxArgs.builder().vector("from", creature).color("color", Rgb.of(0x88A3BE)).build();

        List<Vec3> early = drawn(new Recorder(false), 0, BrewingDiscoveryCues.SPECIMEN_LIFE, args, BrewingDiscoveryCues::specimenJar);
        List<Vec3> late = drawn(new Recorder(false), 9, BrewingDiscoveryCues.SPECIMEN_LIFE, args, BrewingDiscoveryCues::specimenJar);

        double earlyX = early.stream().mapToDouble(Vec3::x).max().orElse(0.0D);
        double lateX = late.stream().mapToDouble(Vec3::x).max().orElse(0.0D);
        assertTrue(earlyX > FEET.x() + 3.0D, "starts at the creature: " + earlyX);
        assertTrue(lateX < FEET.x() + 1.0D, "ends at the bottle: " + lateX);
    }

    private static List<String> drawnSounds(Recorder sink, int age, FxArgs args) {
        sink.sounds.clear();
        drawn(sink, age, BrewingDiscoveryCues.SEERS_LIFE, args, BrewingDiscoveryCues::seersDraught);
        return sink.sounds;
    }
}
