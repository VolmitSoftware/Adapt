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

class GolemancyDiscoveryCuesTest {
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
    void pathfinderLiftsRingsAndGlintsAndSounds() {
        FxArgs args = FxArgs.builder().number("radius", 24.0D).build();
        Recorder first = draw(GolemancyDiscoveryCues::pathfinder, 0, 30, args);
        Recorder later = draw(GolemancyDiscoveryCues::pathfinder, 9, 30, args);

        assertFalse(first.meshes.isEmpty());
        assertTrue(first.sounds.contains("minecraft:item.spyglass.use"));
        assertTrue(later.sounds.isEmpty());
        assertTrue(later.meshes.size() >= first.meshes.size());
    }

    @Test
    void hoardedGritRunsALineAndStarsOnlyWhenSighted() {
        FxArgs unseen = FxArgs.builder().vector("toward", new Vec3(4, 0, 0)).build();
        FxArgs seen = FxArgs.builder().vector("toward", new Vec3(4, 0, 0)).flag("sight", true).build();
        Recorder blind = draw(GolemancyDiscoveryCues::hoardedGrit, 4, 10, unseen);
        Recorder sighted = draw(GolemancyDiscoveryCues::hoardedGrit, 4, 10, seen);

        assertFalse(blind.meshes.isEmpty());
        assertTrue(sighted.meshes.size() > blind.meshes.size());
        assertTrue(draw(GolemancyDiscoveryCues::hoardedGrit, 0, 10, unseen).sounds.contains("minecraft:entity.experience_orb.pickup"));
    }

    @Test
    void watchfulFramesSnapsABoxInAndFadesOut() {
        FxArgs args = FxArgs.builder().number("width", 0.6D).number("height", 1.8D).build();
        Recorder snap = draw(GolemancyDiscoveryCues::watchfulFrames, 0, 16, args);
        Recorder mid = draw(GolemancyDiscoveryCues::watchfulFrames, 6, 16, args);
        int midAlpha = peakAlpha();
        Recorder end = draw(GolemancyDiscoveryCues::watchfulFrames, 15, 16, args);

        assertFalse(snap.meshes.isEmpty());
        assertTrue(snap.sounds.contains("minecraft:block.amethyst_block.chime"));
        assertTrue(mid.sounds.isEmpty());
        assertTrue(midAlpha > peakAlpha());
        assertTrue(end.meshes.size() <= mid.meshes.size());
    }
}
