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

class DiscoveryEnchantingCuesTest {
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
    void farTravelledRingsTheAscendedSlotForItsOwnerWithTwoChimes() {
        FxArgs args = FxArgs.builder().entity("viewer", OWNER).integer("slot", 0).build();

        Recorder sink = play(DiscoveryEnchantingCues::farTravelled, 22, args, true);

        assertTrue(sink.meshes.getOrDefault(3, 0) >= 1);
        assertTrue(sink.particles > 0);
        assertEquals(List.of(Id.minecraft("block.enchantment_table.use"), Id.minecraft("block.beacon.power_select")), sink.sounds);
    }

    @Test
    void farTravelledShowsNothingToAnyoneElse() {
        FxArgs args = FxArgs.builder().entity("viewer", OWNER).integer("slot", 1).build();

        Recorder sink = play(DiscoveryEnchantingCues::farTravelled, 22, args, false);

        assertTrue(sink.meshes.isEmpty());
        assertTrue(sink.sounds.isEmpty());
        assertEquals(0, sink.particles);
    }

    @Test
    void studiedRunesFlickersAGlyphOnTheCreatureForEveryone() {
        Recorder sink = play(DiscoveryEnchantingCues::studiedRunes, 10,
                FxArgs.builder().number("height", 1.2D).vector("from", new Vec3(0D, 0D, 1D)).build(), false);

        assertTrue(sink.meshes.getOrDefault(0, 0) >= 1);
        assertTrue(sink.particles > 0);
    }
}
