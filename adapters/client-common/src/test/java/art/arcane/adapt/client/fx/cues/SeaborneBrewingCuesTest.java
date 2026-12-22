package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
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

class SeaborneBrewingCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Rgb RED = Rgb.of(0xF82423);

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
    void aWashRunsDownTheBodyAndAClimbRisesInTheBrewColour() {
        FxArgs wash = FxArgs.builder().flag("wash", true).color("color", RED).build();
        Recorder start = draw(SeaborneBrewingCues::rainDilution, 0, SeaborneBrewingCues.WASH_TICKS, wash);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:entity.player.splash"));
        assertTrue(draw(SeaborneBrewingCues::rainDilution, 5, SeaborneBrewingCues.WASH_TICKS, wash).sounds.isEmpty());

        FxArgs rise = FxArgs.builder().flag("rise", true).color("color", RED).build();
        Recorder climb = draw(SeaborneBrewingCues::rainDilution, 0, SeaborneBrewingCues.WASH_TICKS, rise);
        assertFalse(climb.meshes.isEmpty());
        assertTrue(climb.sounds.contains("minecraft:block.brewing_stand.brew"));
    }

    @Test
    void theTridentTinesTrailAndDripThePotionColour() {
        FxArgs args = FxArgs.builder().color("color", RED).build();
        Recorder drawn = draw(SeaborneBrewingCues::tippedTrident, 4, SeaborneBrewingCues.TRIDENT_TICKS, args);
        assertFalse(drawn.meshes.isEmpty());
        assertFalse(drawn.particles.isEmpty());
    }

    @Test
    void theSplashThrowsACrownSpreadsTheColourAndBreaksGlassOnce() {
        FxArgs args = FxArgs.builder().color("color", RED).number("radius", 3.0D).build();
        Recorder start = draw(SeaborneBrewingCues::tippedSplash, 0, SeaborneBrewingCues.SPLASH_TICKS, args);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:block.glass.break"));
        assertTrue(draw(SeaborneBrewingCues::tippedSplash, 4, SeaborneBrewingCues.SPLASH_TICKS, args).sounds.isEmpty());
    }

    @Test
    void theCloudHangsOverTheImpactWithRainAndRainSoundOnEachRound() {
        FxArgs args = FxArgs.builder().color("color", RED).number("radius", 6.0D).build();
        Recorder start = draw(SeaborneBrewingCues::cloudburst, 0, SeaborneBrewingCues.CLOUD_TICKS, args);
        assertTrue(start.meshes.size() >= 4);
        assertTrue(start.sounds.contains("minecraft:weather.rain"));
        Recorder later = draw(SeaborneBrewingCues::cloudburst, 20, SeaborneBrewingCues.CLOUD_TICKS, args);
        assertFalse(later.meshes.isEmpty());
        assertTrue(later.sounds.isEmpty());
    }
}
