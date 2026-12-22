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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingEnchantingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
    private static final Id BOOK_PUT = Id.minecraft("item.book.put");

    private static final class Recorder implements CueKit.Sink {
        private int meshes;
        private final List<Id> sounds = new ArrayList<>();
        private int particles;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes++;
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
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
            return SOUTH;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        long count(Id sound) {
            return sounds.stream().filter(sound::equals).count();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            drawing.draw(new CueKit(sink, age, lifetime, true, ANCHOR, args, 7, Id.adapt("crafting"), new Random(3)));
        }
        return sink;
    }

    @Test
    void anEtchedReforgeChimesOncePerEnchantmentAndRingsTheTable() {
        Recorder three = run(CraftingEnchantingCues::etchedReforge, 16, FxArgs.builder().integer("count", 3).build());
        Recorder one = run(CraftingEnchantingCues::etchedReforge, 16, FxArgs.builder().integer("count", 1).build());

        assertEquals(3L, three.count(CHIME));
        assertEquals(1L, one.count(CHIME));
        assertTrue(three.meshes > 0);
        assertTrue(three.particles > 0);
    }

    @Test
    void aRaisedReforgeAddsASecondRingAndAHighChime() {
        Recorder raised = run(CraftingEnchantingCues::etchedReforge, 16, FxArgs.builder().integer("count", 1).flag("raised", true).build());

        Recorder plain = run(CraftingEnchantingCues::etchedReforge, 16, FxArgs.builder().integer("count", 1).build());
        assertTrue(raised.meshes > plain.meshes);
        assertEquals(2L, raised.count(CHIME));
    }

    @Test
    void anUnpickedRuneSettlesOneBookPutPerBook() {
        Recorder two = run(CraftingEnchantingCues::unpickedRune, 16, FxArgs.builder().integer("books", 2).build());
        Recorder five = run(CraftingEnchantingCues::unpickedRune, 16, FxArgs.builder().integer("books", 5).build());

        assertEquals(2L, two.count(BOOK_PUT));
        assertEquals(5L, five.count(BOOK_PUT));
    }

    @Test
    void aScribedLibraryPlaysOneLibrarianSoundAndTreasureAddsAChime() {
        Recorder plain = run(CraftingEnchantingCues::scribedLibrary, 18, FxArgs.builder().integer("level", 3).build());
        Recorder treasure = run(CraftingEnchantingCues::scribedLibrary, 18, FxArgs.builder().integer("level", 1).flag("treasure", true).build());

        assertEquals(1L, plain.count(Id.minecraft("entity.villager.work_librarian")));
        assertFalse(plain.sounds.contains(CHIME));
        assertEquals(1L, treasure.count(CHIME));
        assertTrue(treasure.meshes > plain.meshes);
        assertTrue(plain.particles > 0);
    }
}
