package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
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

class BrewingPairCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int GROUND_CELL = 63;
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final UUID OWNER = new UUID(7L, 9L);

    private static final class Recorder implements CueKit.Sink {
        private final boolean firstPerson;
        private final List<String> sounds = new ArrayList<>();

        Recorder(boolean firstPerson) {
            this.firstPerson = firstPerson;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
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
            return firstPerson;
        }

        @Override
        public boolean self(UUID entity) {
            return OWNER.equals(entity);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static List<Vec3> drawn(Recorder sink, int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        WorldMeshes.clear();
        drawing.accept(new CueKit(sink, age, lifetime, true, FEET, args, -1, Id.adapt("brewing"), new Random(3)));
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static List<Vec3> drawn(int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        return drawn(new Recorder(false), age, lifetime, args, drawing);
    }

    private static Vec3 centre(List<Vec3> points) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 point : points) {
            sum = sum.add(point);
        }
        return sum.multiply(1.0D / points.size());
    }

    @Test
    void theBashRingRunsOutToTheBurstRadiusAtShieldHeightAndNoFurther() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x87A363)).number("radius", 3.0D).number("height", 1.15D)
                .vector("contact", FEET.add(0.0D, 1.0D, -0.4D)).build();
        Recorder sink = new Recorder(false);
        double reach = 0.0D;
        for (Vec3 point : drawn(sink, 6, 12, args, BrewingPairCues::bashFlask)) {
            if (Math.abs(point.y() - (FEET.y() + 1.15D)) < 0.05D) {
                reach = Math.max(reach, CueKit.flat(point.subtract(FEET)).length());
            }
        }
        assertEquals(3.0D, reach, 0.05D);
        assertTrue(sink.sounds.isEmpty());
        Recorder first = new Recorder(false);
        drawn(first, 0, 12, args, BrewingPairCues::bashFlask);
        assertEquals(List.of("minecraft:block.glass.break", "minecraft:entity.splash_potion.break"), first.sounds);
    }

    @Test
    void theBulwarkDomeStandsOverTheCloudNoHigherOrWiderThanItsRadius() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0xCD5CAB)).number("radius", 4.0D).number("alpha", 0.35D)
                .integer("ticks", 160).build();
        List<Vec3> points = drawn(40, 160, args, BrewingPairCues::bulwarkCloud);
        assertFalse(points.isEmpty());
        double top = 0.0D;
        for (Vec3 point : points) {
            assertTrue(point.subtract(FEET).length() <= 4.05D, point.toString());
            assertTrue(point.y() >= FEET.y() - 1.05D, point.toString());
            top = Math.max(top, point.y() - FEET.y());
        }
        assertEquals(4.0D, top, 0.1D);
    }

    @Test
    void aStoppedShotSparksOnTheEdgeWithTheShieldSound() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0xCD5CAB)).flag("stop", true).vector("normal", SOUTH)
                .integer("ticks", 8).build();
        Recorder sink = new Recorder(false);
        List<Vec3> points = drawn(sink, 0, 8, args, BrewingPairCues::bulwarkCloud);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(point.subtract(FEET).length() < 0.6D, point.toString());
        }
        assertEquals(List.of("minecraft:item.shield.block"), sink.sounds);
    }

    @Test
    void theGuardDraughtBeadsStayBetweenTheShieldAndTheBody() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x7CAFC6)).integer("ticks", 7).text("hand", "off").build();
        Recorder sink = new Recorder(false);
        List<Vec3> points = drawn(sink, 2, 7, args, BrewingPairCues::guardDraught);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(CueKit.flat(point.subtract(FEET)).length() < 0.8D, point.toString());
            assertTrue(point.y() > FEET.y() + 1.0D && point.y() < FEET.y() + 1.9D, point.toString());
        }
    }

    @Test
    void inFirstPersonTheTonicDrawsOnlyTheBreathWellAhead() {
        FxArgs args = FxArgs.builder().text("free", "off").vector("direction", SOUTH).build();
        List<Vec3> points = drawn(new Recorder(true), 5, 12, args, BrewingPairCues::fistBadge);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(point.z() >= FEET.z() + 0.5D, point.toString());
        }
    }

    @Test
    void theInkSheetGrowsToTheSentRadiusAndNoFurther() {
        FxArgs args = FxArgs.builder().number("radius", 2.0D).integer("ticks", 160).build();
        double reach = 0.0D;
        for (Vec3 point : drawn(20, 160, args, BrewingPairCues::inkSpread)) {
            reach = Math.max(reach, CueKit.flat(point.subtract(FEET)).length());
        }
        assertEquals(2.0D, reach, 0.05D);
    }

    @Test
    void thePoisonersCloudThinsAsItAges() {
        FxArgs args = FxArgs.builder().number("radius", 3.0D).integer("ticks", 80).color("color", Rgb.of(0x87A363)).build();
        assertTrue(alpha(drawn(10, 80, args, BrewingPairCues::poisonersCloud)) > alpha(drawn(65, 80, args, BrewingPairCues::poisonersCloud)));
    }

    @Test
    void theMendedRingClosesInwardAndOnlyTheFirstOneRings() {
        FxArgs args = FxArgs.builder().number("height", 1.8D).number("radius", 0.5D).flag("first", true).build();
        double early = 0.0D;
        for (Vec3 point : drawn(1, 24, args, BrewingPairCues::mendedHour)) {
            early = Math.max(early, CueKit.flat(point.subtract(FEET)).length());
        }
        double late = 0.0D;
        for (Vec3 point : drawn(14, 24, args, BrewingPairCues::mendedHour)) {
            late = Math.max(late, CueKit.flat(point.subtract(FEET)).length());
        }
        assertTrue(late < early, early + " " + late);
        Recorder first = new Recorder(false);
        drawn(first, 0, 24, args, BrewingPairCues::mendedHour);
        assertEquals(List.of("minecraft:block.bell.resonate"), first.sounds);
        Recorder later = new Recorder(false);
        drawn(later, 0, 24, FxArgs.builder().number("height", 1.8D).number("radius", 0.5D).build(), BrewingPairCues::mendedHour);
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void theEchoRingMarksTheSentRadiusOnTheGroundAndTicksTwice() {
        FxArgs args = FxArgs.builder().number("radius", 4.0D).integer("ticks", 20).build();
        double reach = 0.0D;
        for (Vec3 point : drawn(10, 24, args, BrewingPairCues::echoSplash)) {
            reach = Math.max(reach, CueKit.flat(point.subtract(FEET)).length());
            assertTrue(point.y() < FEET.y() + 0.3D, point.toString());
        }
        assertEquals(4.0D, reach, 0.1D);
        Recorder start = new Recorder(false);
        drawn(start, 0, 24, args, BrewingPairCues::echoSplash);
        Recorder half = new Recorder(false);
        drawn(half, 10, 24, args, BrewingPairCues::echoSplash);
        assertEquals(List.of("minecraft:block.note_block.hat"), start.sounds);
        assertEquals(List.of("minecraft:block.note_block.hat"), half.sounds);
    }

    @Test
    void theStopwatchHoldsRingAndBandThenThawsWithTwoTicks() {
        FxArgs held = FxArgs.builder().number("height", 1.8D).number("radius", 0.5D).build();
        List<Vec3> points = drawn(12, 40, held, BrewingPairCues::stopwatchFlask);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(CueKit.flat(point.subtract(FEET)).length() <= 0.75D, point.toString());
        }
        FxArgs thaw = FxArgs.builder().number("height", 1.8D).number("radius", 0.5D).flag("thaw", true).build();
        assertFalse(drawn(3, 40, thaw, BrewingPairCues::stopwatchFlask).isEmpty());
        assertTrue(drawn(20, 40, thaw, BrewingPairCues::stopwatchFlask).isEmpty());
        Recorder tick = new Recorder(false);
        drawn(tick, 0, 40, thaw, BrewingPairCues::stopwatchFlask);
        Recorder tock = new Recorder(false);
        drawn(tock, 4, 40, thaw, BrewingPairCues::stopwatchFlask);
        assertEquals(List.of("minecraft:block.note_block.hat"), tick.sounds);
        assertEquals(List.of("minecraft:block.note_block.hat"), tock.sounds);
    }

    private static int alpha(List<Vec3> ignored) {
        int strongest = 0;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            for (int colour : batch.colors()) {
                strongest = Math.max(strongest, colour >>> 24);
            }
        }
        return strongest;
    }
}
