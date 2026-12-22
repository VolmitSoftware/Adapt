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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Swords and Pickaxe pair cues, drawn against a recording sink. */
class SwordsPickaxeCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);

    private static final class Recorder implements CueKit.Sink {
        private final List<String> sounds = new ArrayList<>();
        private int particles;
        private int meshes;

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
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes++;
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            meshes++;
        }
    }

    @Test
    void pickbladeCutsWithSteelAndChipsStone() {
        Recorder sink = run(8, FxArgs.EMPTY, SwordsPickaxeCues::pickblade);

        assertTrue(sink.meshes > 0);
        assertTrue(sink.particles > 0);
        assertTrue(sink.sounds.contains("minecraft:entity.player.attack.sweep"));
        assertTrue(sink.sounds.contains("minecraft:block.stone.hit"));
    }

    @Test
    void deepKillGathersMoreFlecksPerTier() {
        Recorder low = run(10, FxArgs.builder().integer("tier", 1).integer("stacks", 1).flag("kill", false).build(), SwordsPickaxeCues::deepKill);
        Recorder high = run(10, FxArgs.builder().integer("tier", 4).integer("stacks", 1).flag("kill", false).build(), SwordsPickaxeCues::deepKill);

        assertTrue(high.particles > low.particles);
        assertEquals(0, low.meshes);
    }

    @Test
    void deepKillAKillAddsARingAndAThud() {
        Recorder kill = run(10, FxArgs.builder().integer("tier", 2).integer("stacks", 2).flag("kill", true).build(), SwordsPickaxeCues::deepKill);

        assertTrue(kill.meshes > 0);
        assertTrue(kill.sounds.contains("minecraft:block.deepslate.place"));
    }

    @Test
    void shatterRingsOnAStunAndChipsMoreForABrokenWall() {
        Recorder held = run(12, FxArgs.builder().flag("stun", true).integer("wall", 0).build(), SwordsPickaxeCues::shatter);
        Recorder loose = run(12, FxArgs.builder().flag("stun", false).integer("wall", 0).build(), SwordsPickaxeCues::shatter);
        Recorder walled = run(12, FxArgs.builder().flag("stun", false).integer("wall", 2).build(), SwordsPickaxeCues::shatter);

        assertTrue(held.meshes > loose.meshes);
        assertTrue(walled.particles > loose.particles);
        assertTrue(held.sounds.contains("minecraft:block.anvil.land"));
        assertFalse(loose.sounds.isEmpty());
    }

    private static Recorder run(int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, -1, Id.adapt("swords"), new Random(3)));
        }
        return sink;
    }
}
