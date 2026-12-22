package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nether leading Golemancy: Hellforge, Skull Battery and Furnace Heart draw. */
class NetherGolemCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);

    private static final class Recorder implements CueKit.Sink {
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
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
            meshes.add(mesh);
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
    }

    private static Recorder drawn(Consumer<CueKit> look, int age, int lifetime, FxArgs args) {
        Recorder recorder = new Recorder();
        look.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, 7, Id.adapt("nether"), new Random(age)));
        return recorder;
    }

    @Test
    void aGolemMovedToItsOwnerLandsInARingOfEmbers() {
        FxArgs args = FxArgs.builder().build();

        Recorder landing = drawn(NetherGolemCues::hellforge, 0, NetherGolemCues.HELLFORGE_TICKS, args);

        assertTrue(!landing.meshes.isEmpty(), "ember ring on the ground");
        assertTrue(!landing.particles.isEmpty(), "embers at its feet");
        assertEquals(1, landing.sounds.size());
    }

    @Test
    void aGolemAfloatInLavaStandsInSteam() {
        FxArgs args = FxArgs.builder().flag("lava", true).build();

        Recorder afloat = drawn(NetherGolemCues::hellforge, 4, NetherGolemCues.HELLFORGE_TICKS, args);

        assertTrue(!afloat.meshes.isEmpty(), "scorch ring under it");
        assertTrue(!afloat.particles.isEmpty(), "steam rising");
    }

    @Test
    void aShruggedOffBlastFlashesAShellRoundTheGolem() {
        FxArgs args = FxArgs.builder().flag("ward", true).build();

        Recorder flash = drawn(NetherGolemCues::hellforge, 0, NetherGolemCues.HELLFORGE_TICKS, args);

        assertTrue(!flash.meshes.isEmpty(), "ember shell");
        assertTrue(!flash.particles.isEmpty(), "sparks off the body");
    }

    @Test
    void theArmLiftsAndBlackSmokeFollowsTheSkull() {
        FxArgs args = FxArgs.builder().vector("to", new Vec3(2.0D, 0.0D, 0.0D)).build();

        Recorder start = drawn(NetherGolemCues::skullBattery, 0, NetherGolemCues.BATTERY_TICKS, args);
        Recorder later = drawn(NetherGolemCues::skullBattery, 8, NetherGolemCues.BATTERY_TICKS, args);

        assertTrue(!start.meshes.isEmpty(), "raised arm");
        assertTrue(!start.particles.isEmpty(), "smoke at the muzzle");
        assertEquals(1, start.sounds.size());
        assertEquals(0, later.sounds.size());
        assertTrue(later.particles.isEmpty(), "the smoke is over");
    }

    @Test
    void theEruptionBlazesRunsARingToTheRadiusAndSoundsTwice() {
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();

        Recorder first = drawn(NetherGolemCues::furnaceHeart, 0, NetherGolemCues.HEART_TICKS, args);
        Recorder third = drawn(NetherGolemCues::furnaceHeart, 2, NetherGolemCues.HEART_TICKS, args);

        assertTrue(!first.meshes.isEmpty(), "flames and ring on the ground");
        assertTrue(!first.particles.isEmpty(), "embers and smoke off the body");
        assertEquals(1, first.sounds.size());
        assertEquals(1, third.sounds.size());
    }
}
