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

/** The cues of Crafting leading Discovery: each draws geometry and sounds once. */
class CraftingDiscoveryCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Id PAGE = Id.minecraft("item.book.page_turn");
    private static final Id SHIELD_BREAK = Id.minecraft("item.shield.break");
    private static final Id SMITHING = Id.minecraft("block.smithing_table.use");
    private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");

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
    void aStudiedPlateCutDrawsTwoRingsAndRustlesOnce() {
        Recorder cut = run(CraftingDiscoveryCues::studiedPlate, 8,
                FxArgs.builder().number("cut", 6.0D).vector("direction", SOUTH).build());

        assertTrue(cut.meshes > 0);
        assertTrue(cut.particles > 0);
        assertEquals(1L, cut.count(PAGE));
        assertEquals(1, cut.sounds.size());
    }

    @Test
    void aSeamHitDrawsTheSeamAndCracksOnceWithSparksOnlyWhenCritical() {
        Recorder critical = run(CraftingDiscoveryCues::seamFinder, 12,
                FxArgs.builder().text("kind", "hit").flag("critical", true).vector("direction", SOUTH).build());
        Recorder partial = run(CraftingDiscoveryCues::seamFinder, 12,
                FxArgs.builder().text("kind", "hit").flag("critical", false).vector("direction", SOUTH).build());

        assertTrue(critical.meshes > 0);
        assertEquals(1L, critical.count(SHIELD_BREAK));
        assertTrue(critical.particles > partial.particles);
    }

    @Test
    void aCompletedStudyOpensASilentLensRingAtTheTarget() {
        Recorder study = run(CraftingDiscoveryCues::seamFinder, 12,
                FxArgs.builder().text("kind", "study").vector("target", ANCHOR.add(0.0D, 1.0D, 4.0D)).build());

        assertTrue(study.meshes > 0);
        assertTrue(study.sounds.isEmpty());
    }

    @Test
    void settingARelicRingsTheSmithingTableThenTheChime() {
        Recorder set = run(CraftingDiscoveryCues::relicSettings, 12, FxArgs.builder().text("kind", "set").build());

        assertTrue(set.meshes > 0);
        assertEquals(List.of(SMITHING, CHIME), set.sounds);
    }

    @Test
    void aRelicActingShowsASmallSilentRing() {
        Recorder act = run(CraftingDiscoveryCues::relicSettings, 12, FxArgs.builder().text("kind", "act").build());

        assertTrue(act.meshes > 0);
        assertTrue(act.particles > 0);
        assertFalse(act.sounds.iterator().hasNext());
    }
}
