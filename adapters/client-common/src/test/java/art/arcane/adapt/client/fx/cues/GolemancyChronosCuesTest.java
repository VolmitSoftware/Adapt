package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemancyChronosCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private static final class Recorder implements CueKit.Sink {
        private final Map<Object, WorldMeshes.Mesh> meshes = new LinkedHashMap<>();
        private final List<String> sounds = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final CueKit.Camera camera;

        private Recorder(CueKit.Camera camera) {
            this.camera = camera;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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
            meshes.put(key, mesh);
            WorldMeshes.show(key, mesh);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return draw(cue, age, lifetime, args, null);
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, CueKit.Camera camera) {
        WorldMeshes.clear();
        Recorder sink = new Recorder(camera);
        cue.accept(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("golemancy"), new Random(5)));
        return sink;
    }

    /** The highest vertex alpha drawn this frame, 0 to 255. */
    private static int peakAlpha() {
        int peak = 0;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            for (int color : batch.colors()) {
                peak = Math.max(peak, color >>> 24);
            }
        }
        return peak;
    }

    @Test
    void tickKeeperDrawsItsRingAndBothHandsAndTicksOnce() {
        FxArgs args = FxArgs.builder().vector("center", new Vec3(2, 0, 1)).number("radius", 4.0D).number("speed", 3.0D).build();
        Recorder first = draw(GolemancyChronosCues::tickKeeper, 0, 20, args);

        assertEquals(3, first.meshes.size());
        assertTrue(first.sounds.contains("minecraft:block.comparator.click"));
        assertTrue(draw(GolemancyChronosCues::tickKeeper, 7, 20, args).sounds.isEmpty());
    }

    @Test
    void stillSentryDrawsItsDomeAndAStalledShotChimes() {
        FxArgs field = FxArgs.builder().number("radius", 6.0D).number("height", 6.0D).integer("ticks", 24).build();
        Recorder dome = draw(GolemancyChronosCues::stillSentry, 8, 24, field);
        Recorder stall = draw(GolemancyChronosCues::stillSentry, 0, 6, FxArgs.builder().flag("stall", true).build());

        assertFalse(dome.meshes.isEmpty());
        assertFalse(dome.sounds.contains("minecraft:block.amethyst_block.chime"));
        assertEquals(1, stall.meshes.size());
        assertTrue(stall.sounds.contains("minecraft:block.amethyst_block.chime"));
    }

    @Test
    void ironDebtRunsASandThreadToThePlayerAndTicks() {
        FxArgs args = FxArgs.builder().vector("to", new Vec3(3, -1, 0)).build();
        Recorder early = draw(GolemancyChronosCues::ironDebt, 0, 10, args);
        Recorder late = draw(GolemancyChronosCues::ironDebt, 6, 10, args);

        assertFalse(early.meshes.isEmpty());
        assertTrue(early.sounds.contains("minecraft:block.comparator.click"));
        assertTrue(late.sounds.isEmpty());
        assertTrue(late.meshes.size() >= early.meshes.size());
    }
}
