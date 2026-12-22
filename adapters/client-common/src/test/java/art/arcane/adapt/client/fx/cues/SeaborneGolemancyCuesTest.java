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

class SeaborneGolemancyCuesTest {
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
    void stormChargeCracksABoltToTheMobAndLightsACopperGolem() {
        FxArgs plain = FxArgs.builder().vector("to", FEET.add(3.0D, 1.0D, 0.0D)).number("height", 2.7D).build();
        Recorder iron = draw(SeaborneGolemancyCues::stormCharge, 0, SeaborneGolemancyCues.CHARGE_TICKS, plain);
        assertFalse(iron.meshes.isEmpty());
        assertTrue(iron.sounds.contains("minecraft:block.copper.place"));
        FxArgs copper = FxArgs.builder().vector("to", FEET.add(3.0D, 1.0D, 0.0D)).number("height", 2.7D).flag("copper", true).build();
        Recorder lit = draw(SeaborneGolemancyCues::stormCharge, 2, SeaborneGolemancyCues.CHARGE_TICKS, copper);
        assertTrue(lit.meshes.size() > draw(SeaborneGolemancyCues::stormCharge, 2, SeaborneGolemancyCues.CHARGE_TICKS, plain).meshes.size());
        assertTrue(draw(SeaborneGolemancyCues::stormCharge, 5, SeaborneGolemancyCues.CHARGE_TICKS, plain).sounds.isEmpty());
    }

    @Test
    void riptideMusterStreaksOnLaunchAndRingsOnLanding() {
        FxArgs launch = FxArgs.builder().vector("to", FEET.add(6.0D, 0.0D, 0.0D)).number("height", 2.7D).build();
        Recorder start = draw(SeaborneGolemancyCues::riptideMuster, 0, SeaborneGolemancyCues.MUSTER_TICKS, launch);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:item.trident.riptide_1"));
        FxArgs land = FxArgs.builder().flag("land", true).number("radius", 3.0D).build();
        Recorder ring = draw(SeaborneGolemancyCues::riptideMuster, 0, SeaborneGolemancyCues.MUSTER_TICKS, land);
        assertFalse(ring.meshes.isEmpty());
        assertTrue(ring.sounds.contains("minecraft:entity.player.splash"));
        assertTrue(draw(SeaborneGolemancyCues::riptideMuster, 4, SeaborneGolemancyCues.MUSTER_TICKS, land).sounds.isEmpty());
    }

    @Test
    void bosunsHeaveHasAWindupAThrowAndALandingEachWithOneSound() {
        FxArgs windup = FxArgs.builder().integer("phase", 0).number("height", 2.7D).build();
        Recorder up = draw(SeaborneGolemancyCues::bosunsHeave, 0, SeaborneGolemancyCues.HEAVE_TICKS, windup);
        assertFalse(up.meshes.isEmpty());
        assertTrue(up.sounds.contains("minecraft:entity.iron_golem.attack"));
        FxArgs thrown = FxArgs.builder().integer("phase", 1).number("height", 2.7D).vector("to", FEET.add(0.0D, 1.0D, 4.0D)).build();
        Recorder flung = draw(SeaborneGolemancyCues::bosunsHeave, 0, SeaborneGolemancyCues.HEAVE_TICKS, thrown);
        assertFalse(flung.meshes.isEmpty());
        assertTrue(flung.sounds.contains("minecraft:item.trident.riptide_1"));
        FxArgs landing = FxArgs.builder().integer("phase", 2).number("radius", 2.5D).id("block", Id.minecraft("sand")).build();
        Recorder crash = draw(SeaborneGolemancyCues::bosunsHeave, 0, SeaborneGolemancyCues.HEAVE_TICKS, landing);
        assertFalse(crash.meshes.isEmpty());
        assertTrue(crash.sounds.contains("minecraft:item.trident.hit_ground"));
        assertTrue(draw(SeaborneGolemancyCues::bosunsHeave, 5, SeaborneGolemancyCues.HEAVE_TICKS, landing).sounds.isEmpty());
    }
}
