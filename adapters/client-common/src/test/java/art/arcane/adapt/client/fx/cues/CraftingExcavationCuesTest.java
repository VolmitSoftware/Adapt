package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingExcavationCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Id GRAVEL = Id.minecraft("block.gravel.break");
    private static final Id ROOTED = Id.minecraft("block.rooted_dirt.place");

    private static final class Recorder implements CueKit.Sink {
        private final List<Id> sounds = new ArrayList<>();
        private final List<Float> pitches = new ArrayList<>();
        private int particles;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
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
            pitches.add(pitch);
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
            return SOUTH;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        long count(Id sound) {
            return sounds.stream().filter(sound::equals).count();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            drawing.draw(new CueKit(sink, age, lifetime, true, ANCHOR, args, 7, Id.adapt("crafting"), new Random(3)));
        }
        return sink;
    }

    @Test
    void aStonebiterBiteCrunchesOnceWithDust() {
        Recorder bite = run(CraftingExcavationCues::stonebiter, 6, FxArgs.builder().id("block", Id.minecraft("deepslate")).build());

        assertEquals(1L, bite.count(GRAVEL));
        assertTrue(bite.particles > 0);
    }

    @Test
    void aWiderTallerRampartThrowsMoreEarth() {
        Recorder small = run(CraftingExcavationCues::earthwork, 24,
                FxArgs.builder().vector("along", new Vec3(1.0D, 0.0D, 0.0D)).integer("width", 5).integer("height", 3).integer("rise", 10).build());
        Recorder large = run(CraftingExcavationCues::earthwork, 24,
                FxArgs.builder().vector("along", new Vec3(1.0D, 0.0D, 0.0D)).integer("width", 9).integer("height", 3).integer("rise", 10).build());

        assertEquals(1L, small.count(ROOTED));
        assertEquals(1L, large.count(ROOTED));
        assertTrue(large.particles > small.particles);
    }

    @Test
    void aFullerLayerTampsAtAHigherPitch() {
        Recorder first = run(CraftingExcavationCues::packedEarth, 12, FxArgs.builder().number("points", 1.0D).number("cap", 8.0D).build());
        Recorder full = run(CraftingExcavationCues::packedEarth, 12, FxArgs.builder().number("points", 8.0D).number("cap", 8.0D).build());

        assertEquals(1L, first.count(ROOTED));
        assertTrue(first.particles > 0);
        assertTrue(full.pitches.get(0) > first.pitches.get(0));
    }
}
