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
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Field Plan and Greenhouse draw geometry, play one sound per use, and fade out. */
class ArchitectHerbalismCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.5D, 10.5D);
    private static int nextEntity = 3000;

    /** Records what a cue drew: mesh calls, particles and sounds. */
    private static final class Recorder implements CueKit.Sink {
        private final List<Object> meshes = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(key);
            WorldMeshes.show(key, mesh);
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
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return new Vec3(0.0D, 0.0D, 1.0D);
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
        public CueKit.Camera camera() {
            return null;
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.Mesh first = frames.apply(0);
            if (first != null) {
                WorldMeshes.show(key, first);
            }
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        WorldMeshes.clear();
        Recorder recorder = new Recorder();
        cue.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, nextEntity++, Id.adapt("architect"), new Random(age)));
        return recorder;
    }

    private static FxArgs field(int mode, boolean circle) {
        return FxArgs.builder().integer("mode", mode).number("width", 15.0D).number("depth", 15.0D).flag("circle", circle)
                .integer("count", 40).build();
    }

    private static FxArgs house(int mode) {
        return FxArgs.builder().integer("mode", mode).number("width", 9.0D).number("depth", 9.0D).number("height", 6.0D)
                .integer("count", 30).build();
    }

    @Test
    void aFieldSetupSweepsASoilStripBehindAChalkEdgeAndPlantsOnce() {
        Recorder first = draw(ArchitectHerbalismCues::fieldPlan, 0, ArchitectHerbalismCues.FIELD_TICKS, field(0, false));
        Recorder middle = draw(ArchitectHerbalismCues::fieldPlan, 8, ArchitectHerbalismCues.FIELD_TICKS, field(0, false));
        Recorder last = draw(ArchitectHerbalismCues::fieldPlan, ArchitectHerbalismCues.SOW_TICKS, ArchitectHerbalismCues.FIELD_TICKS, field(0, false));

        assertEquals(2, first.meshes.size());
        assertEquals(Id.minecraft("item.hoe.till"), first.sounds.getFirst());
        assertTrue(middle.sounds.isEmpty());
        assertFalse(middle.particles.isEmpty());
        assertEquals(Id.minecraft("item.crop.plant"), last.sounds.getFirst());
    }

    @Test
    void aCircleFieldSweepsADiscAndAReapPlaysTheCropBreakOnce() {
        Recorder disc = draw(ArchitectHerbalismCues::fieldPlan, 6, ArchitectHerbalismCues.FIELD_TICKS, field(0, true));
        Recorder reap = draw(ArchitectHerbalismCues::fieldPlan, 0, ArchitectHerbalismCues.FIELD_TICKS, field(1, false));

        assertEquals(2, disc.meshes.size());
        assertEquals(1, reap.sounds.size());
        assertEquals(Id.minecraft("block.crop.break"), reap.sounds.getFirst());
    }

    @Test
    void aGreenhousePulseSparklesWithoutASoundAndStops() {
        Recorder pulse = draw(ArchitectHerbalismCues::greenhouse, 0, ArchitectHerbalismCues.GREENHOUSE_TICKS, house(0));
        Recorder late = draw(ArchitectHerbalismCues::greenhouse, ArchitectHerbalismCues.SPARKLE_TICKS + 1,
                ArchitectHerbalismCues.GREENHOUSE_TICKS, house(0));

        assertFalse(pulse.particles.isEmpty());
        assertTrue(pulse.sounds.isEmpty());
        assertTrue(late.particles.isEmpty());
    }

    @Test
    void aGreenhouseHarvestRisesFloorByFloorWithOneCropBreak() {
        Recorder first = draw(ArchitectHerbalismCues::greenhouse, 0, ArchitectHerbalismCues.GREENHOUSE_TICKS, house(1));
        Recorder next = draw(ArchitectHerbalismCues::greenhouse, 6, ArchitectHerbalismCues.GREENHOUSE_TICKS, house(1));

        assertEquals(2, first.meshes.size());
        assertEquals(1, first.sounds.size());
        assertTrue(next.sounds.isEmpty());
        assertEquals(2, next.meshes.size());
    }

    @Test
    void aRegisteredGreenhouseOutlinesItsFootprintWithOneChime() {
        Recorder set = draw(ArchitectHerbalismCues::greenhouse, 0, ArchitectHerbalismCues.GREENHOUSE_TICKS, house(2));

        assertEquals(4, set.meshes.size());
        assertEquals(Id.minecraft("block.amethyst_block.chime"), set.sounds.getFirst());
    }
}
