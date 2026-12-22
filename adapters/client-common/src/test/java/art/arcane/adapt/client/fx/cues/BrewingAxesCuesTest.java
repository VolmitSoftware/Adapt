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

class BrewingAxesCuesTest {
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

    @Test
    void theCrescentSweepsTheWholeWidenedArcAndNoFurther() {
        FxArgs args = FxArgs.builder().number("yaw", 0.0D).number("half", 60.0D).number("radius", 3.0D)
                .color("color", Rgb.of(0xFFC700)).build();

        List<Vec3> points = drawn(new Recorder(), 6, 12, args, BrewingAxesCues::splittingDraught);

        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            Vec3 out = point.subtract(FEET);
            double angle = Math.toDegrees(Math.atan2(Math.abs(out.x()), out.z()));
            assertTrue(angle < 61.0D, "angle " + angle);
        }
    }

    @Test
    void theCrescentHasFadedByTheLastTick() {
        FxArgs args = FxArgs.builder().number("yaw", 0.0D).number("half", 60.0D).number("radius", 3.0D).build();

        List<Vec3> points = drawn(new Recorder(), 11, 12, args, BrewingAxesCues::splittingDraught);

        assertTrue(points.size() <= 2 * 16 * 4 * 2);
    }

    @Test
    void theCrescentLayersItsStripUnderTheSweepOnceAtTheStart() {
        FxArgs args = FxArgs.builder().number("yaw", 0.0D).number("half", 60.0D).number("radius", 3.0D).build();
        Recorder sink = new Recorder();

        drawn(sink, 0, 12, args, BrewingAxesCues::splittingDraught);
        drawn(sink, 1, 12, args, BrewingAxesCues::splittingDraught);

        assertEquals(List.of("minecraft:entity.player.attack.sweep", "minecraft:item.axe.strip"), sink.sounds);
    }

    @Test
    void aShudderBreaksWoodAndShakesDustLoose() {
        FxArgs args = FxArgs.builder().integer("phase", 0).integer("logs", 5).color("color", Rgb.of(0xD9C043)).build();
        Recorder sink = new Recorder();

        drawn(sink, 0, 14, args, BrewingAxesCues::groveTonic);

        assertEquals(List.of("minecraft:block.wood.break"), sink.sounds);
        assertTrue(sink.particles > 0);
    }

    @Test
    void aSaplingPopPlantsOnceAndThrowsSaplings() {
        FxArgs args = FxArgs.builder().integer("phase", 1).integer("count", 2).build();
        Recorder sink = new Recorder();

        drawn(sink, 0, 14, args, BrewingAxesCues::groveTonic);

        assertEquals(List.of("minecraft:item.crop.plant"), sink.sounds);
        assertTrue(sink.particles > 0);
    }

    @Test
    void eachLinkedCreatureGetsAThreadAndAScrapeForTwoTicks() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x87A363)).integer("count", 2).vector("from", FEET.add(0.0D, 1.0D, 0.0D))
                .vector("t0", FEET.add(4.0D, 1.0D, 0.0D)).vector("t1", FEET.add(-4.0D, 1.0D, 3.0D)).build();
        Recorder sink = new Recorder();

        List<Vec3> early = drawn(sink, 0, 8, args, BrewingAxesCues::rendingMist);
        drawn(sink, 1, 8, args, BrewingAxesCues::rendingMist);
        List<Vec3> late = drawn(new Recorder(), 4, 8, args, BrewingAxesCues::rendingMist);

        assertFalse(early.isEmpty());
        assertTrue(late.isEmpty());
        assertEquals(2, sink.sounds.size());
        assertTrue(sink.sounds.stream().allMatch("minecraft:item.axe.scrape"::equals));
    }
}
