package art.arcane.adapt.client.wave;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaveRuntimeTest {
    @Test
    void coneKeepsOnlyPointsFacingItsDirection() {
        FxFrame.Shock cone = new FxFrame.Shock(Vec3.ZERO, 4.0D, 1.0D, 4, new Vec3(0.0D, 0.0D, 1.0D), 90.0D);
        assertTrue(WaveRuntime.inCone(cone, Math.PI / 2.0D));
        assertTrue(WaveRuntime.inCone(cone, Math.PI / 2.0D + Math.toRadians(44.0D)));
        assertFalse(WaveRuntime.inCone(cone, Math.PI / 2.0D + Math.toRadians(46.0D)));
        assertFalse(WaveRuntime.inCone(cone, -Math.PI / 2.0D));
    }

    @Test
    void ringKeepsEveryPoint() {
        FxFrame.Shock ring = new FxFrame.Shock(Vec3.ZERO, 4.0D, 1.0D, 4);
        assertTrue(WaveRuntime.inCone(ring, Math.PI));
    }

    @Test
    void aBreakWaveStagesEachBlockInOrderAndClearsItsStages() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.BreakWave(1, List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0)), 1, 2));

        for (int tick = 0; tick < 4; tick++) {
            runtime.tick(world);
        }

        assertEquals(List.of("0,0,0@0", "0,0,0@5", "1,0,0@0", "0,0,0@-1", "1,0,0@5", "1,0,0@-1"), world.calls);
        assertEquals(0, runtime.running());
    }

    @Test
    void aShockRingGrowsToItsRadiusOverItsTravel() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.Shock(new Vec3(0, 64, 0), 8.0D, 1.0D, 4));

        runtime.tick(world);
        assertEquals(2.0D, runtime.rings().get(0)[3]);
        runtime.tick(world);
        runtime.tick(world);
        runtime.tick(world);

        assertEquals(0, runtime.running());
        assertTrue(world.bounces > 0);
    }

    @Test
    void aFlyInArcsToItsTargetAndPlaysItsSoundOnArrival() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("diamond"), 2, new Vec3(0, 0, 0), new Vec3(4, 0, 0),
                FxFrame.NO_ENTITY, 4, 1.0D, Id.minecraft("entity.item.pickup")));

        for (int tick = 0; tick < 6; tick++) {
            runtime.tick(world);
        }

        assertEquals(8, world.sprites.size());
        assertEquals("2.0,1.0", world.sprites.get(1));
        assertEquals(List.of("minecraft:entity.item.pickup"), world.sounds);
        assertEquals(0, runtime.running());
    }

    @Test
    void anExperienceFlyInDrawsOrbsInsteadOfItems() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("experience_bottle"), 2, new Vec3(0, 0, 0), new Vec3(4, 0, 0),
                FxFrame.NO_ENTITY, 4, 1.0D, null, 9));

        for (int tick = 0; tick < 6; tick++) {
            runtime.tick(world);
        }

        assertEquals(8, world.orbs.size());
        assertEquals(0, world.sprites.size());
    }

    private static final class RecordingWorld implements WaveWorld {
        private final List<String> calls = new ArrayList<>();
        private final List<String> orbs = new ArrayList<>();
        private final List<String> sprites = new ArrayList<>();
        private final List<String> sounds = new ArrayList<>();
        private int bounces;

        @Override
        public void destroyProgress(int id, int x, int y, int z, int stage) {
            calls.add(x + "," + y + "," + z + "@" + stage);
        }

        @Override
        public void bounce(double x, double y, double z, double strength) {
            bounces++;
        }

        @Override
        public void itemSprite(Id item, double x, double y, double z) {
            sprites.add(x + "," + y);
        }

        @Override
        public void experienceSprite(double x, double y, double z) {
            orbs.add(x + "," + y);
        }

        @Override
        public void sound(Id sound, double x, double y, double z) {
            sounds.add(sound.toString());
        }

        @Override
        public double[] entityPosition(int entityId) {
            return null;
        }
    }
}
