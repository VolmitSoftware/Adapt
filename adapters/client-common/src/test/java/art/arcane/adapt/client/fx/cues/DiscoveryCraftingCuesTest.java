package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryCraftingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64D, 10.5D);
    private static final UUID OWNER = UUID.randomUUID();

    private static final class Recorder implements CueKit.Sink {
        private final Map<Integer, Integer> meshes = new HashMap<>();
        private final List<Id> sounds = new ArrayList<>();
        private int particles;
        private int age;
        private final boolean owner;

        private Recorder(boolean owner) {
            this.owner = owner;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.merge(age, 1, Integer::sum);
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
        public boolean self(UUID entity) {
            return owner && OWNER.equals(entity);
        }
    }

    private static Recorder play(CueSet.Drawing drawing, int lifetime, FxArgs args, boolean owner) {
        Recorder sink = new Recorder(owner);
        for (int age = 0; age < lifetime; age++) {
            sink.age = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("discovery"), new Random(5)));
        }
        return sink;
    }

    @Test
    void rememberedStoresDrawsTheLineToTheHandWithOneLidSoundForItsOwner() {
        FxArgs args = FxArgs.builder().entity("viewer", OWNER).vector("to", ANCHOR.add(4D, 1D, 2D)).integer("ticks", 20).build();

        Recorder sink = play(DiscoveryCraftingCues::rememberedStores, 20, args, true);

        assertTrue(sink.meshes.getOrDefault(0, 0) >= 1);
        assertTrue(sink.meshes.getOrDefault(10, 0) >= 2);
        assertEquals(List.of(Id.minecraft("block.barrel.open")), sink.sounds);
    }

    @Test
    void rememberedStoresShowsNothingToAnyoneElse() {
        FxArgs args = FxArgs.builder().entity("viewer", OWNER).vector("to", ANCHOR.add(4D, 1D, 2D)).build();

        Recorder sink = play(DiscoveryCraftingCues::rememberedStores, 20, args, false);

        assertTrue(sink.meshes.isEmpty());
        assertTrue(sink.sounds.isEmpty());
    }

    @Test
    void patternBookTracesTheGearAsItIsTakenWithAPageTurn() {
        Recorder sink = play(DiscoveryCraftingCues::patternBook, 12, FxArgs.builder().entity("viewer", OWNER).build(), true);

        assertTrue(sink.meshes.getOrDefault(1, 0) >= 4);
        assertTrue(sink.particles > 0);
        assertEquals(List.of(Id.minecraft("item.book.page_turn")), sink.sounds);
    }

    @Test
    void patternBookFlaresOnAPatternedCraft() {
        Recorder sink = play(DiscoveryCraftingCues::patternBook, 12,
                FxArgs.builder().entity("viewer", OWNER).flag("craft", true).build(), true);

        assertTrue(sink.meshes.getOrDefault(1, 0) >= 1);
        assertTrue(sink.particles > 0);
        assertEquals(List.of(Id.minecraft("block.enchantment_table.use")), sink.sounds);
    }

    @Test
    void trimLoreFlashesOnThePieceForEveryoneWithOneClink() {
        Recorder sink = play(DiscoveryCraftingCues::trimLore, 8,
                FxArgs.builder().number("height", 1.3D).vector("from", new Vec3(0D, 0D, 1D)).build(), false);

        assertTrue(sink.meshes.getOrDefault(0, 0) >= 1);
        assertTrue(sink.particles > 0);
        assertEquals(List.of(Id.minecraft("item.armor.equip_netherite")), sink.sounds);
    }
}
