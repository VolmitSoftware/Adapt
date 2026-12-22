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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeaborneDiscoveryCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);

    private static final class Recorder implements CueKit.Sink {
        private final List<Id> particles = new ArrayList<>();
        private final List<String> sounds = new ArrayList<>();
        private final Map<Object, WorldMeshes.Mesh> meshes = new HashMap<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec.type());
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
        public boolean self(int entityId) {
            return false;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= 63 ? 1.0D : Double.NaN;
        }

        @Override
        public CueKit.Fluid fluid(int x, int y, int z) {
            return null;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.put(key, mesh);
            WorldMeshes.show(key, mesh);
        }

        @Override
        public CueKit.Camera camera() {
            return new CueKit.Camera(new UiCamera(FEET.x(), FEET.y(), FEET.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, false);
        }
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        WorldMeshes.clear();
        Recorder recorder = new Recorder();
        cue.accept(new CueKit(recorder, age, lifetime, true, FEET, args, 7, Id.adapt("seaborne"), new Random(age)));
        return recorder;
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void sonarRipplesRunOutOneAfterAnotherAndPingOnce() {
        FxArgs args = FxArgs.builder().number("radius", 24.0D).build();
        Recorder start = draw(SeaborneDiscoveryCues::sonarTrident, 0, SeaborneDiscoveryCues.SONAR_TICKS, args);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:block.conduit.ambient.short"));
        Recorder later = draw(SeaborneDiscoveryCues::sonarTrident, 12, SeaborneDiscoveryCues.SONAR_TICKS, args);
        assertTrue(later.meshes.size() >= 2);
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void theShimmerClimbsTheBodyWithAChimeOnTheFirstTick() {
        Recorder start = draw(SeaborneDiscoveryCues::tideOfKnowledge, 0, SeaborneDiscoveryCues.SHIMMER_TICKS, FxArgs.EMPTY);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:block.amethyst_block.chime"));
        assertTrue(draw(SeaborneDiscoveryCues::tideOfKnowledge, 6, SeaborneDiscoveryCues.SHIMMER_TICKS, FxArgs.EMPTY).sounds.isEmpty());
    }

    @Test
    void theGlyphTurnsAndOnlyACriticalTurnsAPage() {
        FxArgs critical = FxArgs.builder().flag("critical", true).build();
        Recorder crit = draw(SeaborneDiscoveryCues::taughtTines, 0, SeaborneDiscoveryCues.GLYPH_TICKS, critical);
        assertFalse(crit.meshes.isEmpty());
        assertTrue(crit.sounds.contains("minecraft:item.book.page_turn"));
        Recorder plain = draw(SeaborneDiscoveryCues::taughtTines, 0, SeaborneDiscoveryCues.GLYPH_TICKS, FxArgs.EMPTY);
        assertFalse(plain.meshes.isEmpty());
        assertTrue(plain.sounds.isEmpty());
    }
}
