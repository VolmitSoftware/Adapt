package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcavationGolemancyCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);

    private static final class Recorder implements CueKit.Sink {
        private final List<Id> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
        private final List<IntFunction<WorldMeshes.Mesh>> plays = new ArrayList<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec.type());
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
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

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            plays.add(frames);
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y < 64 ? 1.0D : Double.NaN;
        }

        private boolean heard(String sound) {
            return sounds.contains(Id.parse(sound));
        }

        private int drawn() {
            return particles.size() + meshes.size() + plays.size();
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(java.util.function.Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        cue.accept(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("excavation"), new Random(3)));
        return sink;
    }

    @Test
    void theCrewHandoffHeavesSoilAndGlintsUnderTheRepairClank() {
        Recorder first = draw(ExcavationGolemancyCues::earthworkCrew, 0, ExcavationGolemancyCues.CREW_TICKS,
                FxArgs.builder().flag("assign", true).build());

        assertTrue(first.heard("minecraft:entity.iron_golem.repair"));
        assertTrue(first.drawn() > 0);
        assertFalse(draw(ExcavationGolemancyCues::earthworkCrew, 4, ExcavationGolemancyCues.CREW_TICKS,
                FxArgs.builder().flag("assign", true).build()).heard("minecraft:entity.iron_golem.repair"));
    }

    @Test
    void theCrewDigThrowsChipsTowardTheCell() {
        Recorder dig = draw(ExcavationGolemancyCues::earthworkCrew, 0, ExcavationGolemancyCues.CREW_TICKS,
                FxArgs.builder().vector("direction", new Vec3(1.0D, 0.0D, 0.0D)).integer("blocks", 4).build());

        assertTrue(dig.heard("minecraft:block.rooted_dirt.break"));
        assertTrue(dig.drawn() > 0);
    }

    @Test
    void thePitchDrawsAnArcAndTheStrikeADrawnBlow() {
        Recorder arc = draw(ExcavationGolemancyCues::pitchToTheGuard, 6, ExcavationGolemancyCues.PITCH_TICKS,
                FxArgs.builder().vector("to", new Vec3(14.5D, 64.0D, 10.5D)).integer("ticks", 20).build());
        Recorder blow = draw(ExcavationGolemancyCues::pitchToTheGuard, 0, ExcavationGolemancyCues.STRIKE_TICKS,
                FxArgs.builder().flag("strike", true).build());

        assertTrue(arc.drawn() > 0);
        assertTrue(blow.heard("minecraft:entity.iron_golem.attack"));
        assertTrue(blow.drawn() > 0);
    }

    @Test
    void theSentinelRisesInThreeClayBodiesAndCrumblesToChips() {
        Recorder rise = draw(ExcavationGolemancyCues::claySentinel, 6, ExcavationGolemancyCues.SENTINEL_TICKS,
                FxArgs.builder().integer("ticks", ExcavationGolemancyCues.RISE_END).build());
        Recorder start = draw(ExcavationGolemancyCues::claySentinel, 0, ExcavationGolemancyCues.SENTINEL_TICKS,
                FxArgs.builder().build());
        Recorder crumble = draw(ExcavationGolemancyCues::claySentinel, 0, ExcavationGolemancyCues.CRUMBLE_TICKS,
                FxArgs.builder().flag("crumble", true).build());

        assertTrue(rise.meshes.size() >= 3);
        assertTrue(start.heard("minecraft:block.mud.break"));
        assertTrue(crumble.heard("minecraft:block.mud.break"));
        assertTrue(crumble.drawn() > 0);
    }

    @Test
    void theRiseIsGoneOnceTheGolemStands() {
        Recorder late = draw(ExcavationGolemancyCues::claySentinel, ExcavationGolemancyCues.RISE_END + 6,
                ExcavationGolemancyCues.SENTINEL_TICKS, FxArgs.builder().integer("ticks", ExcavationGolemancyCues.RISE_END).build());

        assertTrue(late.meshes.isEmpty());
    }
}
