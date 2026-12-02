package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChronosStateCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);
    private static final Id DIAL = Id.adapt("chrono_dial");
    private static final Id HAND = Id.adapt("chrono_hand");
    private static final Id HAND_SMALL = Id.adapt("chrono_hand_small");
    private static final Id SWEEP = Id.adapt("chrono_sweep");

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private Vec3 motion;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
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
            return motion;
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

        private List<Drawn> of(Id type) {
            return drawn.stream().filter((Drawn one) -> one.spec().type().equals(type)).toList();
        }
    }

    private static CueKit kit(Recorder sink, int age, boolean attached, int entity, FxArgs args) {
        return new CueKit(sink, age, 1, attached, ANCHOR, args, entity, Id.adapt("chronos"), new Random(3));
    }

    private static Recorder field(double factor, int ticks, int from, int until) {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("factor", factor).integer("ticks", ticks).number("radius", 0.8D).build();
        for (int age = from; age < until; age++) {
            FieldLookCues.timeField(kit(sink, age, true, -1, args));
        }
        return sink;
    }

    @Test
    void aStalledFieldLaysALevelFaceWithAHandThatDoesNotMove() {
        Recorder sink = field(0.0D, 400, 0, 90);

        List<Drawn> faces = sink.of(DIAL);
        assertEquals(5, faces.size());
        for (Drawn face : faces) {
            assertEquals(Vec3.UP, face.velocity());
            assertEquals(faces.get(0).at(), face.at());
        }
        List<Drawn> hands = sink.of(HAND);
        assertEquals(10, hands.size());
        for (Drawn hand : hands) {
            assertEquals(hands.get(0).at(), hand.at());
            assertEquals(0.0D, hand.velocity().y(), 1.0E-9D);
        }
        assertTrue(sink.of(SWEEP).isEmpty());
        assertTrue(sink.of(Id.adapt("clock_tick")).isEmpty());
    }

    @Test
    void theShortHandCreepsRoundAsTheStallRunsDown() {
        List<Drawn> early = field(0.0D, 400, 0, 1).of(HAND_SMALL);
        List<Drawn> late = field(0.0D, 400, 198, 199).of(HAND_SMALL);

        assertEquals(1, early.size());
        assertEquals(1, late.size());
        assertEquals(-1.0D, early.get(0).velocity().dot(late.get(0).velocity()), 1.0E-2D);
    }

    @Test
    void aFieldStopsLayingBeforeItClosesSoTheFaceFadesWithIt() {
        assertFalse(field(0.0D, 100, 0, 82).drawn.isEmpty());
        assertTrue(field(0.0D, 100, 83, 100).drawn.isEmpty());
    }

    @Test
    void aRunningFieldSweepsItsHandEveryTick() {
        Recorder sink = field(2.0D, 400, 0, 10);

        List<Drawn> sweeps = sink.of(SWEEP);
        assertEquals(10, sweeps.size());
        assertEquals(Math.cos(Math.toRadians(12.0D)), sweeps.get(0).velocity().dot(sweeps.get(1).velocity()), 1.0E-9D);
        assertTrue(sink.of(HAND).isEmpty());
    }

    @Test
    void aBandLiesInItsPlaneWithEveryDashAlongIt() {
        for (Vec3 normal : List.of(Vec3.UP, new Vec3(1, 0, 0), new Vec3(0.6D, 0.8D, 0))) {
            Recorder sink = new Recorder();
            ChronosStateCues.band(kit(sink, 0, false, -1, FxArgs.EMPTY), ANCHOR, normal, 2.0D, 8, 30.0D);

            assertEquals(8, sink.drawn.size());
            for (Drawn dash : sink.drawn) {
                Vec3 spoke = dash.at().subtract(ANCHOR);
                assertEquals(2.0D, spoke.length(), 1.0E-9D);
                assertEquals(0.0D, spoke.dot(normal), 1.0E-9D);
                assertEquals(0.0D, dash.velocity().dot(normal), 1.0E-9D);
                assertEquals(0.0D, dash.velocity().dot(spoke), 1.0E-9D);
            }
        }
    }

    @Test
    void theEscapeTrailDrawsNothingAtRestAndStreamsBackWhenRunning() {
        Recorder still = new Recorder();
        still.motion = new Vec3(0.0D, -0.01D, 0.0D);
        Recorder running = new Recorder();
        running.motion = new Vec3(0.4D, 0.0D, 0.0D);
        for (int age = 0; age < 20; age++) {
            ChronosStateCues.escapeHourTrail(kit(still, age, true, 7, FxArgs.EMPTY));
            ChronosStateCues.escapeHourTrail(kit(running, age, true, 7, FxArgs.EMPTY));
        }

        assertTrue(still.drawn.isEmpty());
        List<Drawn> streaks = running.of(SWEEP);
        assertFalse(streaks.isEmpty());
        for (Drawn streak : streaks) {
            assertTrue(streak.at().x() < ANCHOR.x());
            assertEquals(1.0D, streak.velocity().dot(new Vec3(-1.0D, 0.0D, 0.0D)), 1.0E-9D);
        }
    }

    @Test
    void theAuraTurnsOnceAndAgainOnAnAnchorOnly() {
        Recorder once = new Recorder();
        Recorder anchored = new Recorder();
        for (int age = 0; age < 36; age++) {
            ChronosStateCues.aura(kit(once, age, false, -1, FxArgs.EMPTY));
            ChronosStateCues.aura(kit(anchored, age, true, -1, FxArgs.EMPTY));
        }

        assertEquals(1, once.of(Id.adapt("chrono_dial_small")).size());
        assertEquals(6, once.of(HAND_SMALL).size());
        assertEquals(2, anchored.of(Id.adapt("chrono_dial_small")).size());
        assertEquals(12, anchored.of(HAND_SMALL).size());
    }
}
