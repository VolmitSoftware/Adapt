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

/** Nether leading Enchanting: Soul Kindling, Kindled Blade and Soulbrand draw. */
class NetherPairCuesGTest {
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
    void aSearedCreatureStandsInSoulFlames() {
        FxArgs args = FxArgs.builder().integer("ticks", 80).build();

        Recorder burning = drawn(NetherPairCuesG::soulKindling, 10, 80, args);

        assertTrue(!burning.meshes.isEmpty(), "soul flame tongues at its feet");
    }

    @Test
    void aPaidKillEndsInAnExperienceRing() {
        FxArgs args = FxArgs.builder().flag("xp", true).build();

        Recorder first = drawn(NetherPairCuesG::soulKindling, 0, NetherPairCuesG.KINDLING_TICKS, args);

        assertTrue(!first.meshes.isEmpty(), "the ring on the ground");
        assertTrue(!first.particles.isEmpty(), "soul wisps off the body");
        assertEquals(1, first.sounds.size());
    }

    @Test
    void theKindledBladeBurnsAlongTheWeaponAndSoundsOnce() {
        FxArgs args = FxArgs.builder().integer("ticks", 120).build();

        Recorder start = drawn(NetherPairCuesG::kindledBlade, 0, 120, args);
        Recorder later = drawn(NetherPairCuesG::kindledBlade, 30, 120, args);

        assertTrue(!start.meshes.isEmpty(), "flame line along the blade");
        assertEquals(2, start.sounds.size());
        assertEquals(0, later.sounds.size());
    }

    @Test
    void aBurstHitThrowsAFlameFromTheStruckCreature() {
        FxArgs args = FxArgs.builder().flag("hit", true).build();

        assertTrue(!drawn(NetherPairCuesG::kindledBlade, 1, 120, args).meshes.isEmpty());
    }

    @Test
    void soulbrandRunsARingOutToTheBurstRadiusAndAChainIsQuieter() {
        FxArgs lone = FxArgs.builder().number("radius", 4.0D).build();
        FxArgs chained = FxArgs.builder().number("radius", 4.0D).flag("chain", true).build();

        Recorder burst = drawn(NetherPairCuesG::soulbrand, 0, NetherPairCuesG.BRAND_TICKS, lone);
        Recorder ripple = drawn(NetherPairCuesG::soulbrand, 0, NetherPairCuesG.BRAND_TICKS, chained);

        assertTrue(!burst.meshes.isEmpty(), "ring and flames on the ground");
        assertTrue(!burst.particles.isEmpty(), "soul wisps off the body");
        assertTrue(burst.particles.size() > ripple.particles.size());
    }
}
