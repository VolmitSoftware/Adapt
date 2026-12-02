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

class GolemancyCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();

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
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("golemancy"), new Random(5));
    }

    @Test
    void nodeRingLiesOnTheClickedFaceAndClosesInward() {
        for (Vec3 normal : List.of(new Vec3(1, 0, 0), new Vec3(0, -1, 0), new Vec3(0, 0, -1), Vec3.UP)) {
            Recorder sink = new Recorder();
            GolemancyCues.nodePlace(kit(sink, 0, 6, FxArgs.builder().vector("normal", normal).build()));

            assertFalse(sink.drawn.isEmpty());
            for (Drawn drawn : sink.drawn) {
                Vec3 offset = drawn.at().subtract(ANCHOR);
                assertEquals(-0.06D, offset.dot(normal), 1.0E-9D);
                assertEquals(0.0D, drawn.velocity().dot(normal), 1.0E-9D);
                assertTrue(offset.add(normal.multiply(0.06D)).dot(drawn.velocity()) < 0.0D);
            }
        }
    }

    @Test
    void frostShatterFollowsTheStruckFaceNotTheFlight() {
        Recorder sink = new Recorder();
        Vec3 flight = new Vec3(0.9D, -0.2D, 0.1D);
        Vec3 ground = Vec3.UP;
        GolemancyCues.frostShatter(kit(sink, 0, 1, FxArgs.builder().vector("direction", flight).vector("normal", ground).build()));

        int splinters = 0;
        int rime = 0;
        for (Drawn drawn : sink.drawn) {
            if (drawn.spec().type().equals(Id.adapt("frost_splinter"))) {
                splinters++;
                assertTrue(drawn.velocity().y() > 0.0D);
            }
            if (drawn.spec().type().equals(Id.minecraft("dust"))) {
                rime++;
                assertEquals(0.04D, drawn.at().y() - ANCHOR.y(), 1.0E-9D);
            }
        }
        assertEquals(9, splinters);
        assertEquals(8, rime);
    }

    @Test
    void frostShatterOnACreatureGuessesTheFaceAndLeavesNoRime() {
        Recorder sink = new Recorder();
        GolemancyCues.frostShatter(kit(sink, 0, 1, FxArgs.builder().vector("direction", new Vec3(0.9D, -0.2D, 0.1D)).build()));

        assertTrue(sink.drawn.stream().noneMatch((Drawn drawn) -> drawn.spec().type().equals(Id.minecraft("dust"))));
        for (Drawn drawn : sink.drawn) {
            if (drawn.spec().type().equals(Id.adapt("frost_splinter"))) {
                assertTrue(drawn.velocity().x() < 0.0D);
            }
        }
    }

    @Test
    void strandRunsFromEndToEndWithoutLeavingTheLine() {
        Recorder sink = new Recorder();
        Vec3 from = new Vec3(0, 64, 0);
        Vec3 to = new Vec3(6, 64, 0);
        for (int age = 0; age < 12; age++) {
            CueKit kit = kit(sink, age, 12, FxArgs.EMPTY);
            GolemancyPairCues.strand(kit, kit.brush("adapt:thread"), kit.brush("adapt:animus"), from, to, 9, 0.0D);
        }

        double reach = 0.0D;
        for (Drawn drawn : sink.drawn) {
            assertEquals(64.0D, drawn.at().y(), 1.0E-9D);
            assertEquals(0.0D, drawn.at().z(), 1.0E-9D);
            assertTrue(drawn.at().x() > 0.0D && drawn.at().x() <= 6.0D + 1.0E-9D);
            assertTrue(drawn.at().x() >= reach - 1.0E-9D);
            reach = Math.max(reach, drawn.at().x());
        }
        assertEquals(6.0D, reach, 1.0E-9D);
    }
}
