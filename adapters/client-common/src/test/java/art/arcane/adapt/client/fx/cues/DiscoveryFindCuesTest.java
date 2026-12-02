package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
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
        private int meshes;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes++;
        }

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
    void heartIsOneInkedSurfaceHeldOverTheHeadWithNoParticles() {
        Recorder sink = play(DiscoveryFindCues::inkedHeart, 10, FxArgs.EMPTY);
        assertTrue(sink.drawn.isEmpty());
        assertEquals(10, sink.meshes);
    }

    @Test
    void armorPlatesCloseAsSurfacesNotMoteRings() {
        Recorder sink = play(DiscoveryFindCues::armorMotes, 8, FxArgs.builder().number("snap", 1.0D).build());
        assertTrue(sink.drawn.isEmpty());
        assertEquals(16, sink.meshes);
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
