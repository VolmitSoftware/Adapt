package art.arcane.adapt.client.wave;

import art.arcane.adapt.api.world.FlyInPath;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.fx.ItemFlight;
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
                FxFrame.NO_ENTITY, 4, 1.0D, null, 9, FlyInSpec.FlightEnd.HAND, FlyInSpec.Orientation.SPIN));

        for (int tick = 0; tick < 6; tick++) {
            runtime.tick(world);
        }

        assertEquals(8, world.orbs.size());
        assertEquals(0, world.sprites.size());
    }

    @Test
    void aFlightToASpotLandsWholeAndAPointFlightShrinksIntoIt() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("oak_log"), 1, Vec3.ZERO, new Vec3(4, 0, 0), FxFrame.NO_ENTITY, 4,
                0.0D, null));
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("ender_pearl"), 1, Vec3.ZERO, new Vec3(0, 0, 4), FxFrame.NO_ENTITY,
                4, 0.0D, null, 0, FlyInSpec.FlightEnd.POINT, FlyInSpec.Orientation.SPIN));

        for (int tick = 0; tick < 4; tick++) {
            runtime.tick(world);
        }

        ItemFlight.Model log = world.models.get(6);
        ItemFlight.Model pearl = world.models.get(7);
        assertEquals("minecraft:oak_log", log.item().toString());
        assertEquals(4.0D, log.position().x(), 1.0E-9D);
        assertEquals(FlyInPath.ITEM_SCALE, log.scale(), 1.0E-9D);
        assertEquals(4.0D, pearl.position().z(), 1.0E-9D);
        assertEquals(0.0D, pearl.scale(), 1.0E-9D);
        assertEquals(4, world.ends);
    }

    @Test
    void aFlightToAnEntityFlysToItsLandingAndShrinksIntoIt() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        world.landing = new Vec3(2, 1, 0);
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("arrow"), 1, Vec3.ZERO, new Vec3(9, 9, 9), 7, 4, 0.0D, null, 0,
                FlyInSpec.FlightEnd.OFF_HAND, FlyInSpec.Orientation.NOSE_FIRST));

        for (int tick = 0; tick < 4; tick++) {
            runtime.tick(world);
        }

        assertEquals(List.of("7:OFF_HAND", "7:OFF_HAND", "7:OFF_HAND", "7:OFF_HAND"), world.landings);
        ItemFlight.Model last = world.models.get(3);
        assertEquals(2.0D, last.position().x(), 1.0E-9D);
        assertEquals(1.0D, last.position().y(), 1.0E-9D);
        assertEquals(0.0D, last.scale(), 1.0E-9D);
        ItemFlight.Model first = world.models.get(0);
        assertEquals(FlyInPath.turn(FlyInSpec.Orientation.NOSE_FIRST, FlyInPath.tangent(Vec3.ZERO, world.landing, 0.0D, 0.25D),
                1.0D, FlyInPath.SPIN_PER_TICK), first.rotation());
    }

    @Test
    void aFlightToAnEntityThisClientDoesNotHaveEndsAtHandHeightOverItsLastKnownFeet() {
        WaveRuntime runtime = new WaveRuntime();
        RecordingWorld world = new RecordingWorld();
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("diamond"), 1, Vec3.ZERO, new Vec3(4, 64, 0), 7, 2, 0.0D, null));

        runtime.tick(world);
        runtime.tick(world);

        Vec3 end = world.models.get(1).position();
        assertEquals(64.0D + FlyInPath.HAND_HEIGHT, end.y(), 1.0E-9D);
    }

    @Test
    void aRepeatOfAFlightTakenThisTickIsDropped() {
        WaveRuntime runtime = new WaveRuntime();
        FxFrame.FlyIn stack = new FxFrame.FlyIn(Id.minecraft("cobblestone"), 1, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 0.6D,
                null);
        runtime.accept(stack);
        runtime.accept(stack);
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("coal"), 1, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 0.6D, null));

        assertEquals(2, runtime.running());
        runtime.tick(new RecordingWorld());
        runtime.accept(stack);
        assertEquals(3, runtime.running());
    }

    @Test
    void aFlightOnTheSamePathWithAnotherCountArcOrSoundIsKept() {
        WaveRuntime runtime = new WaveRuntime();
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("cobblestone"), 1, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 0.6D, null));
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("cobblestone"), 6, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 0.6D, null));
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("cobblestone"), 1, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 1.2D, null));
        runtime.accept(new FxFrame.FlyIn(Id.minecraft("cobblestone"), 1, Vec3.ZERO, new Vec3(4, 0, 0), 7, 8, 0.6D,
                Id.minecraft("entity.item.pickup")));

        assertEquals(4, runtime.running());
    }

    private static final class RecordingWorld implements WaveWorld {
        private final List<String> calls = new ArrayList<>();
        private final List<String> orbs = new ArrayList<>();
        private final List<String> sprites = new ArrayList<>();
        private final List<String> sounds = new ArrayList<>();
        private final List<ItemFlight.Model> models = new ArrayList<>();
        private final List<String> landings = new ArrayList<>();
        private Vec3 landing;
        private int bounces;
        private int ends;

        @Override
        public void destroyProgress(int id, int x, int y, int z, int stage) {
            calls.add(x + "," + y + "," + z + "@" + stage);
        }

        @Override
        public void bounce(double x, double y, double z, double strength) {
            bounces++;
        }

        @Override
        public void item(Object key, ItemFlight.Model model) {
            sprites.add(model.position().x() + "," + model.position().y());
            models.add(model);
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
        public Vec3 landing(int entityId, FlyInSpec.FlightEnd end) {
            landings.add(entityId + ":" + end);
            return landing;
        }

        @Override
        public void endTick() {
            ends++;
        }
    }
}
