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

/** Brewing paired with Herbalism: the ivy that drags a flier down, the tonic wave and the reaping sweep. */
class BrewingHerbalismCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);

    private static final class Recorder implements CueKit.Sink {
        private final List<String> sounds = new ArrayList<>();
        private int particles;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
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
        drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, -1, Id.adapt("brewing"), new Random(3)));
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static FxArgs ivy(int ticks) {
        return FxArgs.builder().color("color", Rgb.of(0x87A363)).vector("top", FEET.add(0.0D, 5.0D, 0.0D))
                .vector("rest", FEET.add(0.0D, 0.0D, 0.0D)).number("height", 1.0D).integer("climb", 6).integer("drag", 10)
                .integer("ticks", ticks).build();
    }

    private static double topOf(List<Vec3> points) {
        double top = Double.NEGATIVE_INFINITY;
        for (Vec3 point : points) {
            top = Math.max(top, point.y());
        }
        return top;
    }

    @Test
    void theIvyClimbsToTheCreatureThenPullsDownAndLetsGo() {
        List<Vec3> growing = drawn(new Recorder(), 2, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);
        List<Vec3> reached = drawn(new Recorder(), 5, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);
        List<Vec3> pulled = drawn(new Recorder(), 20, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);
        List<Vec3> gone = drawn(new Recorder(), 81, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);

        assertFalse(growing.isEmpty());
        assertTrue(topOf(reached) > topOf(growing));
        assertTrue(topOf(pulled) < topOf(reached));
        assertTrue(topOf(gone) < topOf(pulled));
    }

    @Test
    void theIvyPlaysItsThreeSounds() {
        Recorder sink = new Recorder();

        drawn(sink, 0, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);
        drawn(sink, 6, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);
        drawn(sink, 76, 82, ivy(82), BrewingHerbalismCues::stranglingIvy);

        assertEquals(List.of("minecraft:block.vine.place", "minecraft:block.cave_vines.pick_berries",
                "minecraft:block.vine.break"), sink.sounds);
        assertTrue(sink.particles > 0);
    }

    @Test
    void theTonicWaveSpreadsWithItsRadius() {
        FxArgs args = FxArgs.builder().number("radius", 5.0D).build();
        Recorder sink = new Recorder();

        List<Vec3> early = drawn(sink, 0, 12, args, BrewingHerbalismCues::growthPulse);
        List<Vec3> late = drawn(new Recorder(), 8, 12, args, BrewingHerbalismCues::growthPulse);

        assertFalse(early.isEmpty());
        assertFalse(late.isEmpty());
        assertEquals(List.of("minecraft:item.bone_meal.use"), sink.sounds);
    }

    @Test
    void theReapingSweepCutsAndSoundsOnce() {
        FxArgs args = FxArgs.builder().number("radius", 6.0D).color("color", Rgb.of(0xE8C44A)).build();
        Recorder sink = new Recorder();

        List<Vec3> points = drawn(sink, 0, 10, args, BrewingHerbalismCues::reapingSplash);
        drawn(sink, 2, 10, args, BrewingHerbalismCues::reapingSplash);

        assertFalse(points.isEmpty());
        assertEquals(List.of("minecraft:item.hoe.till", "minecraft:block.crop.break"), sink.sounds);
    }
}
