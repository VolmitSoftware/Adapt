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

class ArchitectHunterCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.5D, 10.5D);
    private static int nextEntity = 5000;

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

    private static FxArgs wall(boolean fold, int width) {
        return FxArgs.builder().id("block", Id.minecraft("grass_block")).vector("from", ANCHOR)
                .vector("to", ANCHOR.add(width - 1.0D, 0.0D, 0.0D)).integer("height", 2).flag("fold", fold)
                .id("sound", Id.minecraft("block.grass.step")).build();
    }

    @Test
    void aRisingWallSwellsUpToFiveClodsWithAGravelGrind() {
        Recorder first = draw(ArchitectHunterCues::headwall, 0, ArchitectHunterCues.WALL_TICKS, wall(false, 9));

        assertEquals(ArchitectHunterCues.MAX_SHOWN_CLODS, first.meshes.size());
        assertTrue(first.sounds.contains(Id.minecraft("block.gravel.hit")));
        assertFalse(first.particles.isEmpty());
    }

    @Test
    void theClodsAreGoneOnceTheWallHasRisen() {
        Recorder late = draw(ArchitectHunterCues::headwall, ArchitectHunterCues.RISE_TICKS + 3, ArchitectHunterCues.WALL_TICKS, wall(false, 5));

        assertTrue(late.meshes.isEmpty());
    }

    @Test
    void aFoldingWallShedsCrumbsAndPlaysTheStepSound() {
        Recorder fold = draw(ArchitectHunterCues::headwall, 0, ArchitectHunterCues.WALL_TICKS, wall(true, 3));

        assertEquals(List.of(Id.minecraft("block.grass.step")), fold.sounds);
        assertTrue(fold.meshes.isEmpty());
        assertFalse(fold.particles.isEmpty());
    }

    @Test
    void aMountGlintsWithOneChime() {
        Recorder mount = draw(ArchitectHunterCues::trophyHall, 0, ArchitectHunterCues.HALL_TICKS, FxArgs.builder().flag("head", true).build());

        assertEquals(List.of(Id.minecraft("block.amethyst_block.chime")), mount.sounds);
        assertFalse(mount.particles.isEmpty());
    }

    @Test
    void aTrophyStrikeIsASilentSpark() {
        Recorder strike = draw(ArchitectHunterCues::trophyHall, 0, ArchitectHunterCues.HALL_TICKS, FxArgs.builder().flag("strike", true).build());

        assertTrue(strike.sounds.isEmpty());
        assertFalse(strike.particles.isEmpty());
    }

    @Test
    void aMarkPatsChalkOnTheBackAndTightensABloodRing() {
        Recorder mark = draw(ArchitectHunterCues::markingStone, 0, ArchitectHunterCues.STONE_TICKS,
                FxArgs.builder().id("block", Id.minecraft("stone")).integer("stacks", 3).build());

        assertEquals(List.of(Id.minecraft("block.stone.hit")), mark.sounds);
        assertTrue(mark.particles.size() > 8);
    }
}
