package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.SeekTrails;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangedHitCuesTest {
    @Test
    void theSeekTrailCueHidesTheArrowItRides() {
        int arrow = 7_311;
        assertFalse(SeekTrails.hides(arrow));
        RangedHitCues.seekTrail(new CueKit(new Silent(), 0, 1, true, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY, arrow,
                Id.adapt("ranged"), new Random(1)));
        assertTrue(SeekTrails.hides(arrow));
    }

    @Test
    void theSpotterSightLinesTheGolemsHeadToTheFoeAndPlaysTheGolemsOwnSound() {
        UUID golem = UUID.randomUUID();
        UUID foe = UUID.randomUUID();
        Silent sink = new Silent();
        sink.positions.put(golem, new Vec3(0.0D, 64.0D, 0.0D));
        sink.positions.put(foe, new Vec3(0.0D, 64.0D, 8.0D));
        FxArgs args = FxArgs.builder().entity("golem", golem).entity("foe", foe).number("eye", 2.3D).number("foe_mid", 0.9D)
                .id("sound", Id.minecraft("block.chain.place")).number("pitch", 1.5D).build();
        for (int age = 0; age < 12; age++) {
            sink.meshes.clear();
            RangedHitCues.spotterSight(new CueKit(sink, age, 12, false, new Vec3(0.0D, 64.0D, 0.0D), args, 3, Id.adapt("ranged"), new Random(1)));
            if (age <= 6) {
                assertFalse(sink.meshes.isEmpty(), "tick " + age);
            }
            if (age > 8) {
                assertTrue(sink.meshes.isEmpty(), "tick " + age);
            }
        }
        assertEquals(List.of(Id.minecraft("block.chain.place")), sink.sounds);
    }

    @Test
    void theSpotterSightDrawsNothingWhenEitherBodyIsOutOfSight() {
        Silent sink = new Silent();
        FxArgs args = FxArgs.builder().entity("golem", UUID.randomUUID()).entity("foe", UUID.randomUUID()).build();
        RangedHitCues.spotterSight(new CueKit(sink, 0, 12, false, new Vec3(0.0D, 64.0D, 0.0D), args, 3, Id.adapt("ranged"), new Random(1)));
        assertTrue(sink.meshes.isEmpty());
        assertTrue(sink.sounds.isEmpty());
    }

    private static final class Silent implements CueKit.Sink {
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private final List<Object> meshes = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(key);
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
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
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }
    }
}
