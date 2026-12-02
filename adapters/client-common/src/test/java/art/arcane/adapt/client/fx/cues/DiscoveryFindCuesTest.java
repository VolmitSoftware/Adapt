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

class DiscoveryFindCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private boolean firstPerson;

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
            return firstPerson;
        }
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("discovery"), new Random(5));
    }

    private static Recorder play(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            drawing.draw(kit(sink, age, lifetime, args));
        }
        return sink;
    }

    @Test
    void tallyShowsOneStrokeForAnyFindAndFiveForAFullBank() {
        assertEquals(1, DiscoveryFindCues.tallies(0.0D));
        assertEquals(3, DiscoveryFindCues.tallies(0.5D));
        assertEquals(5, DiscoveryFindCues.tallies(1.0D));
        assertEquals(5, DiscoveryFindCues.tallies(7.0D));
        for (double bank : new double[]{0.0D, 0.25D, 0.5D, 1.0D}) {
            Recorder sink = play(DiscoveryFindCues::luckTally, 12, FxArgs.builder().number("bank", bank).build());
            assertEquals(DiscoveryFindCues.tallies(bank), sink.drawn.size());
            for (Drawn drawn : sink.drawn) {
                assertEquals(Id.adapt("tally_mark"), drawn.spec().type());
            }
        }
    }

    @Test
    void heartIsUprightInItsPlaneAndPointsDown() {
        Vec3 side = new Vec3(1, 0, 0);
        double lowest = Double.MAX_VALUE;
        double widest = 0.0D;
        for (int index = 0; index < DiscoveryFindCues.HEART_POINTS; index++) {
            Vec3 offset = DiscoveryFindCues.heart(ANCHOR, side, index).subtract(ANCHOR);
            assertEquals(0.0D, offset.z(), 1.0E-9D);
            lowest = Math.min(lowest, offset.y());
            widest = Math.max(widest, Math.abs(offset.x()));
        }
        Vec3 tip = DiscoveryFindCues.heart(ANCHOR, side, 0).subtract(ANCHOR);
        assertEquals(lowest, tip.y(), 1.0E-9D);
        assertEquals(0.0D, tip.x(), 1.0E-9D);
        assertTrue(widest <= 0.33D);
    }

    @Test
    void heartIsDrawnOnceRoundOverItsStrokes() {
        Recorder sink = play(DiscoveryFindCues::inkedHeart, 10, FxArgs.EMPTY);
        assertEquals(DiscoveryFindCues.HEART_POINTS, sink.drawn.size());
    }

    @Test
    void inkSlashRunsDownwardAcrossTheChest() {
        Recorder sink = play(DiscoveryFindCues::inkSlash, 3, FxArgs.EMPTY);
        List<Drawn> strokes = sink.drawn.stream().filter((Drawn drawn) -> drawn.spec().type().equals(Id.adapt("ink_stroke"))).toList();
        assertEquals(3, strokes.size());
        for (int stroke = 1; stroke < strokes.size(); stroke++) {
            assertTrue(strokes.get(stroke).at().y() < strokes.get(stroke - 1).at().y());
        }
    }

    @Test
    void armorGleamIsNotDrawnOverTheActorsOwnEyes() {
        Recorder sink = new Recorder();
        sink.firstPerson = true;
        for (int age = 0; age < 5; age++) {
            DiscoveryFindCues.armorGleam(kit(sink, age, 5, FxArgs.EMPTY));
        }
        assertTrue(sink.drawn.isEmpty());
        assertFalse(play(DiscoveryFindCues::armorGleam, 5, FxArgs.EMPTY).drawn.isEmpty());
    }
}
