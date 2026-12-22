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

class ArchitectCraftingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.5D, 10.5D);
    private static int nextEntity = 3000;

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

    private static FxArgs burst(int parts) {
        return FxArgs.builder().id("block", Id.minecraft("stone_bricks")).number("radius", 4.0D).integer("parts", parts).build();
    }

    @Test
    void aBreakdownBurstPlaysOneAnvilLandingAndScattersChips() {
        Recorder first = draw(ArchitectCraftingCues::breakdownCharge, 0, ArchitectCraftingCues.BURST_TICKS, burst(3));

        assertEquals(1, first.sounds.size());
        assertEquals(Id.minecraft("block.anvil.land"), first.sounds.getFirst());
        assertFalse(first.particles.isEmpty());

        Recorder later = draw(ArchitectCraftingCues::breakdownCharge, 3, ArchitectCraftingCues.BURST_TICKS, burst(3));
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void oneFlyingPieceIsShownPerPartUpToSix() {
        assertEquals(2, draw(ArchitectCraftingCues::breakdownCharge, 3, ArchitectCraftingCues.BURST_TICKS, burst(2)).meshes.size());
        assertEquals(ArchitectCraftingCues.MAX_SHOWN_PARTS,
                draw(ArchitectCraftingCues::breakdownCharge, 3, ArchitectCraftingCues.BURST_TICKS, burst(40)).meshes.size());
        assertTrue(draw(ArchitectCraftingCues::breakdownCharge, ArchitectCraftingCues.FLIGHT_TICKS + 1,
                ArchitectCraftingCues.BURST_TICKS, burst(3)).meshes.isEmpty());
    }

    @Test
    void aWorkshopTablePuffsOnceWhenItIsRegistered() {
        Recorder set = draw(ArchitectCraftingCues::workshopWalls, 0, ArchitectCraftingCues.WORKSHOP_TICKS,
                FxArgs.builder().flag("set", true).build());
        Recorder after = draw(ArchitectCraftingCues::workshopWalls, 1, ArchitectCraftingCues.WORKSHOP_TICKS,
                FxArgs.builder().flag("set", true).build());

        assertEquals(1, set.sounds.size());
        assertFalse(set.particles.isEmpty());
        assertTrue(after.sounds.isEmpty());
        assertTrue(after.particles.isEmpty());
    }

    @Test
    void aPullPlaysTheBundleSoundOnceAndRingsPerIngredient() {
        FxArgs three = FxArgs.builder().integer("count", 3).build();
        Recorder first = draw(ArchitectCraftingCues::workshopWalls, 0, ArchitectCraftingCues.WORKSHOP_TICKS, three);
        Recorder fourth = draw(ArchitectCraftingCues::workshopWalls, 3, ArchitectCraftingCues.WORKSHOP_TICKS, three);

        assertEquals(1, first.sounds.size());
        assertFalse(first.particles.isEmpty());
        assertTrue(fourth.sounds.isEmpty());
        assertTrue(fourth.particles.isEmpty());
    }
}
