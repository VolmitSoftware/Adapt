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

class ExcavationDigCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);
    private static final int PET = 7;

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
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, boolean attached, int entityId, FxArgs args) {
        return new CueKit(sink, age, lifetime, attached, ANCHOR, args, entityId, Id.adapt("excavation"), new Random(5));
    }

    private static int count(Recorder sink, String particle) {
        int total = 0;
        for (Drawn drawn : sink.drawn) {
            if (drawn.spec().type().equals(Id.adapt(particle))) {
                total++;
            }
        }
        return total;
    }

    @Test
    void boneTrailIsSilentWhileThePetStandsAndKicksBackWhileItRuns() {
        Recorder sink = new Recorder();
        sink.motion = new Vec3(0.0D, -0.08D, 0.0D);
        for (int age = 0; age < 60; age++) {
            ExcavationDigCues.boneTrail(kit(sink, age, 1, true, PET, FxArgs.EMPTY));
        }
        assertTrue(sink.drawn.isEmpty());

        sink.motion = new Vec3(0.3D, 0.0D, 0.0D);
        for (int age = 0; age < 60; age++) {
            ExcavationDigCues.boneTrail(kit(sink, age, 1, true, PET, FxArgs.EMPTY));
        }
        assertTrue(count(sink, "scuff") > 0);
        assertTrue(count(sink, "bone_shard") > 0);
        for (Drawn drawn : sink.drawn) {
            assertTrue(drawn.at().x() < ANCHOR.x());
            assertTrue(drawn.velocity().x() <= 0.0D);
        }
    }

    @Test
    void boneTrailStopsByItselfWhenTheServerNeverEndsIt() {
        Recorder sink = new Recorder();
        sink.motion = new Vec3(0.3D, 0.0D, 0.0D);
        for (int age = ExcavationDigCues.TRAIL_TICKS; age < ExcavationDigCues.TRAIL_TICKS + 40; age++) {
            ExcavationDigCues.boneTrail(kit(sink, age, 1, true, PET, FxArgs.EMPTY));
        }
        assertTrue(sink.drawn.isEmpty());
    }

    @Test
    void mixedFaceStrikesOffTheFaceTowardThePlayer() {
        for (Vec3 normal : List.of(new Vec3(1, 0, 0), new Vec3(0, -1, 0), new Vec3(0, 0, -1), Vec3.UP)) {
            Recorder sink = new Recorder();
            Vec3 toward = normal.multiply(3.0D).add(0.4D, 0.3D, 0.2D);
            FxArgs args = FxArgs.builder().integer("stone", 4).integer("soft", 2).vector("direction", toward).build();
            for (int age = 0; age <= ExcavationDigCues.SOFT_BEAT; age++) {
                ExcavationDigCues.mixedFace(kit(sink, age, ExcavationDigCues.SOFT_BEAT + 1, false, -1, args));
            }

            assertEquals(normal, ExcavationDigCues.face(toward));
            assertTrue(count(sink, "steel_spark") > 0);
            assertTrue(count(sink, "dirt_clod") > 0);
            for (Drawn drawn : sink.drawn) {
                assertTrue(drawn.at().subtract(ANCHOR).dot(normal) >= 0.52D - 1.0E-9D);
                assertTrue(drawn.velocity().dot(normal) >= 0.0D);
            }
        }
    }

    @Test
    void mixedFaceSkipsThePassWithNothingToBreak() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().integer("stone", 0).integer("soft", 3).vector("direction", Vec3.UP).build();
        ExcavationDigCues.mixedFace(kit(sink, 0, ExcavationDigCues.SOFT_BEAT + 1, false, -1, args));

        assertEquals(0, count(sink, "steel_spark"));
        assertEquals(0, count(sink, "rock_chip"));
        assertTrue(count(sink, "dirt_clod") > 0);
    }

    @Test
    void heldGravelHangsStillThinsOutThenDropsOnce() {
        int ticks = 40;
        FxArgs args = FxArgs.builder().integer("ticks", ticks).integer("blocks", 2).build();
        int[] hung = new int[ticks];
        for (int age = 0; age < ticks; age++) {
            Recorder sink = new Recorder();
            ExcavationDigCues.heldGravel(kit(sink, age, ExcavationDigCues.HOLD_TICKS + 1, false, -1, args));
            hung[age] = count(sink, "held_grit");
            for (Drawn drawn : sink.drawn) {
                assertEquals(Vec3.ZERO, drawn.velocity());
                assertTrue(drawn.at().y() < ANCHOR.y() - 0.5D);
            }
        }
        assertTrue(hung[0] < hung[10]);
        assertTrue(hung[30] < hung[10]);

        Recorder drop = new Recorder();
        ExcavationDigCues.heldGravel(kit(drop, ticks, ExcavationDigCues.HOLD_TICKS + 1, false, -1, args));
        assertFalse(drop.drawn.isEmpty());
        for (Drawn drawn : drop.drawn) {
            assertTrue(drawn.velocity().y() < 0.0D);
        }

        Recorder after = new Recorder();
        for (int age = ticks + 1; age < ticks + 30; age++) {
            ExcavationDigCues.heldGravel(kit(after, age, ExcavationDigCues.HOLD_TICKS + 1, false, -1, args));
        }
        assertTrue(after.drawn.isEmpty());
    }

    @Test
    void dryDigBubblesStayOnThePocketAndEndWithIt() {
        int ticks = 60;
        FxArgs args = FxArgs.builder().integer("ticks", ticks).build();
        Recorder sink = new Recorder();
        for (int age = 1; age < ticks; age++) {
            ExcavationDigCues.dryDig(kit(sink, age, ExcavationDigCues.DRY_TICKS, false, -1, args));
        }
        assertTrue(count(sink, "bubble_stream") > 0);
        for (Drawn drawn : sink.drawn) {
            Vec3 offset = drawn.at().subtract(ANCHOR);
            double reach = Math.max(Math.abs(offset.x()), Math.max(Math.abs(offset.y()), Math.abs(offset.z())));
            assertEquals(0.5D, reach, 1.0E-9D);
            assertTrue(drawn.velocity().y() > 0.0D);
        }

        Recorder after = new Recorder();
        for (int age = ticks; age < ticks + 40; age++) {
            ExcavationDigCues.dryDig(kit(after, age, ExcavationDigCues.DRY_TICKS, false, -1, args));
        }
        assertTrue(after.drawn.isEmpty());
    }
}
