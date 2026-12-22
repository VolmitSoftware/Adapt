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

/** The draws of Grand Library, Enchanted Paving and Inscribed Halls. */
class ArchitectEnchantingCuesTest {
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

    private static FxArgs mode(String mode) {
        return FxArgs.builder().text("mode", mode).build();
    }

    @Test
    void aLibraryEnchantStreamsChalkFromTheShelvesAndFlashesOneGlintPerExtra() {
        FxArgs args = FxArgs.builder().integer("shelves", 32).number("radius", 4.0D).integer("extras", 2).build();
        Recorder first = draw(ArchitectEnchantingCues::grandLibrary, 0, ArchitectEnchantingCues.LIBRARY_TICKS, args);
        Recorder arrive = draw(ArchitectEnchantingCues::grandLibrary, ArchitectEnchantingCues.STREAM_TICKS,
                ArchitectEnchantingCues.LIBRARY_TICKS, args);

        assertEquals(1, first.sounds.size());
        assertEquals(8, first.meshes.size());
        assertTrue(first.particles.isEmpty());
        assertTrue(arrive.sounds.isEmpty());
        assertFalse(arrive.particles.isEmpty());
    }

    @Test
    void aLibraryWithFewShelvesStillDrawsThreeStreamsAndCapsAtTwelve() {
        assertEquals(3, draw(ArchitectEnchantingCues::grandLibrary, 1, ArchitectEnchantingCues.LIBRARY_TICKS,
                FxArgs.builder().integer("shelves", 4).build()).meshes.size());
        assertEquals(ArchitectEnchantingCues.MAX_STREAMS, draw(ArchitectEnchantingCues::grandLibrary, 1,
                ArchitectEnchantingCues.LIBRARY_TICKS, FxArgs.builder().integer("shelves", 400).build()).meshes.size());
    }

    @Test
    void layingABoundBlockLaysOneInkRuneOnItsTopFace() {
        Recorder lay = draw(ArchitectEnchantingCues::enchantedPaving, 0, ArchitectEnchantingCues.PAVING_TICKS, mode("lay"));
        Recorder later = draw(ArchitectEnchantingCues::enchantedPaving, 5, ArchitectEnchantingCues.PAVING_TICKS, mode("lay"));

        assertEquals(1, lay.sounds.size());
        assertEquals(1, later.meshes.size());
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void steppingOntoSoulSpeedPavingLiftsSoulFlecksOnce() {
        Recorder step = draw(ArchitectEnchantingCues::enchantedPaving, 0, ArchitectEnchantingCues.PAVING_TICKS, mode("step"));
        Recorder after = draw(ArchitectEnchantingCues::enchantedPaving, 1, ArchitectEnchantingCues.PAVING_TICKS, mode("step"));

        assertFalse(step.particles.isEmpty());
        assertEquals(1, step.sounds.size());
        assertTrue(after.particles.isEmpty());
        assertTrue(after.sounds.isEmpty());
    }

    @Test
    void bindingAStackClosesAChalkBandAtTheHand() {
        Recorder bind = draw(ArchitectEnchantingCues::enchantedPaving, 2, ArchitectEnchantingCues.PAVING_TICKS, mode("bind"));

        assertEquals(1, bind.meshes.size());
    }

    @Test
    void bindingAHallRunsInkToEachWallThenChalkUpIt() {
        FxArgs args = FxArgs.builder().text("mode", "bind").vector("half", new Vec3(3.0D, 2.0D, 5.0D)).build();
        Recorder start = draw(ArchitectEnchantingCues::inscribedHalls, 0, ArchitectEnchantingCues.DRIFT_TICKS, args);
        Recorder climb = draw(ArchitectEnchantingCues::inscribedHalls, ArchitectEnchantingCues.HALL_REACH_TICKS + 2,
                ArchitectEnchantingCues.DRIFT_TICKS, args);
        Recorder gone = draw(ArchitectEnchantingCues::inscribedHalls, ArchitectEnchantingCues.HALL_TICKS,
                ArchitectEnchantingCues.DRIFT_TICKS, args);

        assertEquals(1, start.sounds.size());
        assertEquals(4, start.meshes.size());
        assertEquals(8, climb.meshes.size());
        assertTrue(gone.meshes.isEmpty());
    }

    @Test
    void aHallDriftsOneQuietInkMoteNearTheLectern() {
        Recorder drift = draw(ArchitectEnchantingCues::inscribedHalls, 0, ArchitectEnchantingCues.DRIFT_TICKS, mode("drift"));

        assertFalse(drift.particles.isEmpty());
        assertTrue(drift.sounds.isEmpty());
        assertTrue(drift.meshes.isEmpty());
    }
}
