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

class NetherCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int FIELD_TICKS = 60;

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private double density = 1.0D;
        private Vec3 look = new Vec3(0.0D, -0.8D, 0.6D);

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
            return density;
        }

        @Override
        public Vec3 motion(int entityId) {
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return look;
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

    private static List<Drawn> hour(int age, double density, double radius) {
        Recorder recorder = new Recorder();
        recorder.density = density;
        FxArgs args = FxArgs.builder().number("radius", radius).integer("ticks", FIELD_TICKS).build();
        NetherCues.witheringHour(new CueKit(recorder, age, 1, true, ANCHOR, args, 7, Id.adapt("nether"), new Random(age)));
        return recorder.drawn;
    }

    private static int hourOver(int from, int until, double density) {
        int total = 0;
        for (int age = from; age < until; age++) {
            total += hour(age, density, 3.0D).size();
        }
        return total;
    }

    @Test
    void witheringHourThinsInHoldsAndThinsOut() {
        int opening = hour(1, 1.0D, 3.0D).size();
        int held = hourOver(20, 28, 1.0D);
        int closing = hourOver(FIELD_TICKS - NetherCues.HOUR_TAIL - 8, FIELD_TICKS - NetherCues.HOUR_TAIL, 1.0D);
        assertTrue(opening > 0);
        assertTrue(opening * 8 < held, "the first ticks draw less than the hold");
        assertTrue(closing < held / 2, "the last ticks draw less than the hold");
    }

    @Test
    void witheringHourStopsDrawingBeforeTheFieldEnds() {
        for (int age = FIELD_TICKS - NetherCues.HOUR_TAIL; age < FIELD_TICKS + 5; age++) {
            assertTrue(hour(age, 1.0D, 3.0D).isEmpty(), "tick " + age);
        }
    }

    @Test
    void witheringHourDrawsEveryTickOfTheHold() {
        for (int age = NetherCues.HOUR_IN; age < FIELD_TICKS - NetherCues.HOUR_TAIL - NetherCues.HOUR_OUT; age++) {
            assertFalse(hour(age, 1.0D, 3.0D).isEmpty(), "tick " + age);
        }
    }

    @Test
    void witheringHourFollowsTheParticleSetting() {
        assertTrue(hourOver(20, 28, 0.25D) < hourOver(20, 28, 1.0D));
    }

    @Test
    void witheringHourStaysInsideTheField() {
        for (int age = 0; age < FIELD_TICKS; age++) {
            for (Drawn drawn : hour(age, 1.0D, 3.0D)) {
                assertTrue(drawn.at().subtract(ANCHOR).length() <= 3.0D + 0.61D, "tick " + age);
                assertTrue(drawn.at().y() >= ANCHOR.y());
            }
        }
    }

    private static int hourOf(Drawn drawn) {
        Vec3 offset = drawn.at().subtract(ANCHOR);
        double degrees = Math.toDegrees(Math.atan2(offset.z(), offset.x()));
        return (int) Math.round((degrees + 360.0D) % 360.0D / 30.0D) % 12;
    }

    @Test
    void witheringHourOpensWithAllTwelveHours() {
        boolean[] seen = new boolean[12];
        for (int age = NetherCues.HOUR_IN; age < NetherCues.HOUR_IN + 3; age++) {
            for (Drawn drawn : hour(age, 1.0D, 3.0D)) {
                Vec3 offset = drawn.at().subtract(ANCHOR);
                if (drawn.spec().type().equals(Id.minecraft("dust")) && offset.y() > 1.0D && offset.y() < 2.9D) {
                    seen[hourOf(drawn)] = true;
                }
            }
        }
        for (int hour = 0; hour < 12; hour++) {
            assertTrue(seen[hour], "rib " + hour);
        }
    }

    @Test
    void witheringHourKeepsItsLastHourUntilTheLookStops() {
        boolean last = false;
        for (int age = FIELD_TICKS - NetherCues.HOUR_TAIL - 3; age < FIELD_TICKS - NetherCues.HOUR_TAIL; age++) {
            for (Drawn drawn : hour(age, 1.0D, 3.0D)) {
                Vec3 offset = drawn.at().subtract(ANCHOR);
                last |= offset.y() > 1.0D && offset.y() < 2.9D && hourOf(drawn) == 11;
            }
        }
        assertTrue(last);
    }

    private static List<Drawn> launch(int age) {
        Recorder recorder = new Recorder();
        NetherCues.skullLaunch(new CueKit(recorder, age, NetherCues.LAUNCH_TICKS, false, ANCHOR, FxArgs.EMPTY, 7,
                Id.adapt("nether"), new Random(3L)));
        return recorder.drawn;
    }

    @Test
    void skullLaunchBlastsAwayFromTheThrow() {
        List<Drawn> burst = launch(0);
        Vec3 sum = Vec3.ZERO;
        for (Drawn drawn : burst) {
            assertFalse(drawn.spec().type().equals(Id.minecraft("explosion")));
            sum = sum.add(drawn.velocity());
        }
        assertFalse(burst.isEmpty());
        assertTrue(sum.z() < 0.0D, "the burst goes back along the throw");
        assertTrue(sum.y() < 0.0D, "and down");
        assertEquals(0.0D, sum.x() / burst.size(), 0.05D);
    }

    @Test
    void skullLaunchLeavesAWakeAfterTheBurst() {
        for (int age = 1; age < NetherCues.LAUNCH_TICKS - 1; age++) {
            assertFalse(launch(age).isEmpty(), "tick " + age);
        }
    }
}
