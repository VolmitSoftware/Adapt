package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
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

/** The cues of the mutation Axes leads with Brewing draw geometry in the potion's colour and sound once. */
class AxesBrewPairCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Rgb POISON = Rgb.of(0x87A363);

    private static final class Recorder implements CueKit.Sink {
        private final List<String> sounds = new ArrayList<>();
        private int particles;
        private CueKit.Camera camera;

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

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
            return camera != null;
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

    private static int meshes(Recorder sink, int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        WorldMeshes.clear();
        drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, -1, Id.adapt("axes"), new Random(3)));
        return WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).size();
    }

    @Test
    void theCoatPoursOntoTheAxeHeadAndSoundsOnce() {
        FxArgs args = FxArgs.builder().color("potion", POISON).flag("coat", true).build();
        Recorder sink = new Recorder();

        int early = meshes(sink, 0, 18, args, AxesPairCuesE::steepedEdge);
        meshes(sink, 1, 18, args, AxesPairCuesE::steepedEdge);

        assertTrue(early > 0);
        assertTrue(sink.particles > 0);
        assertEquals(List.of("minecraft:item.bottle.empty"), sink.sounds);
    }

    @Test
    void aSteepedHitSplashesTheStruckBody() {
        FxArgs args = FxArgs.builder().color("potion", POISON).number("height", 1.8D).build();
        Recorder sink = new Recorder();

        int drawn = meshes(sink, 0, 18, args, AxesPairCuesE::steepedEdge);

        assertTrue(drawn > 0);
        assertTrue(sink.particles > 0);
        assertEquals(List.of("minecraft:entity.splash_potion.break"), sink.sounds);
    }

    @Test
    void aSteepedHitRingClearsTheStruckBody() {
        FxArgs args = FxArgs.builder().color("potion", POISON).number("height", 1.4D).number("width", 0.9D).build();
        for (int age = 0; age < 6; age++) {
            meshes(new Recorder(), age, 18, args, AxesPairCuesE::steepedEdge);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                    assertTrue(Math.hypot(v[at] - FEET.x(), v[at + 2] - FEET.z()) > 0.45D, "ring inside the body on tick " + age);
                }
            }
        }
    }

    @Test
    void theDrawLiftsOffTheBodyThenWindsOnTheAxe() {
        FxArgs args = FxArgs.builder().color("potion", POISON).build();
        Recorder sink = new Recorder();

        int start = meshes(sink, 0, 16, args, AxesPairCuesE::drawnVenom);
        int end = meshes(sink, 12, 16, args, AxesPairCuesE::drawnVenom);

        assertTrue(start > 0);
        assertTrue(end > 0);
        assertTrue(sink.particles > 0);
        assertEquals(List.of("minecraft:item.bottle.fill"), sink.sounds);
    }

    @Test
    void theDrawerSeesTheVenomWindUpAtTheHandAndNothingRoundTheirOwnBody() {
        FxArgs args = FxArgs.builder().color("potion", POISON).build();
        Recorder sink = new Recorder();
        sink.camera = new CueKit.Camera(new UiCamera(FEET.x(), FEET.y() + 1.62D, FEET.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true);

        int start = meshes(sink, 0, 16, args, AxesPairCuesE::drawnVenom);
        int end = meshes(sink, 12, 16, args, AxesPairCuesE::drawnVenom);

        assertEquals(0, start);
        assertTrue(end > 0);
    }

    @Test
    void aDrawnVenomHitIsAQuietSplash() {
        FxArgs args = FxArgs.builder().color("potion", POISON).flag("hit", true).number("height", 1.8D).build();
        Recorder sink = new Recorder();

        int drawn = meshes(sink, 0, 16, args, AxesPairCuesE::drawnVenom);

        assertTrue(drawn > 0);
        assertEquals(List.of("minecraft:entity.splash_potion.break"), sink.sounds);
    }

    @Test
    void sunderedBrewFlipsItsSwirlAndCracksGlassOnce() {
        FxArgs args = FxArgs.builder().color("from", POISON).color("to", Rgb.of(0x5A6C81)).integer("raised", 2)
                .flag("cleared", true).number("height", 1.8D).build();
        Recorder sink = new Recorder();

        int first = meshes(sink, 0, 12, args, AxesPairCuesE::sunderedBrew);
        int late = meshes(sink, 9, 12, args, AxesPairCuesE::sunderedBrew);

        assertTrue(first > 0);
        assertTrue(late > 0);
        assertEquals(List.of("minecraft:block.glass.break"), sink.sounds);
    }

    @Test
    void sunderedBrewWithNothingClearedStillDrawsTheSwirl() {
        FxArgs args = FxArgs.builder().build();

        assertFalse(meshes(new Recorder(), 3, 12, args, AxesPairCuesE::sunderedBrew) == 0);
    }
}
