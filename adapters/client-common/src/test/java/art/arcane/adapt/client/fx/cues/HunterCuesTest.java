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

class HunterCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private Vec3 motion;
        private boolean ownEyes;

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
            return ownEyes;
        }

        private List<Drawn> of(Id type) {
            return drawn.stream().filter((Drawn one) -> one.spec().type().equals(type)).toList();
        }
    }

    private static Recorder burn(boolean ownEyes) {
        Recorder sink = new Recorder();
        sink.ownEyes = ownEyes;
        for (int age = 0; age < 12; age++) {
            HunterCues.fireBlooded(new CueKit(sink, age, 12, false, ANCHOR, FxArgs.EMPTY, 7, Id.adapt("hunter"), new Random(3)));
        }
        return sink;
    }

    private static double closest(Recorder sink) {
        Vec3 eye = ANCHOR.add(0.0D, 1.62D, 0.0D);
        double least = Double.MAX_VALUE;
        for (Drawn drawn : sink.drawn) {
            least = Math.min(least, drawn.at().distance(eye));
        }
        return least;
    }

    @Test
    void theEmberRingStaysOutsideTheBurningPlayersEyeClearance() {
        Recorder own = burn(true);

        assertFalse(own.drawn.isEmpty());
        assertTrue(closest(own) > 1.5D);
    }

    @Test
    void onlookersSeeTheRingCloseOnTheBody() {
        Recorder seen = burn(false);
        double last = 0.0D;
        for (Drawn drawn : seen.drawn) {
            last = Math.hypot(drawn.at().x() - ANCHOR.x(), drawn.at().z() - ANCHOR.z());
        }

        assertTrue(last < 0.8D);
        assertEquals(burn(true).drawn.size(), seen.drawn.size());
    }
}
