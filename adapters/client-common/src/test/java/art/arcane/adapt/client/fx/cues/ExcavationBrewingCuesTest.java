package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.value.Rgb;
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

class ExcavationBrewingCuesTest {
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
    void theSlamWetsTheLineUnderTheSplashBreak() {
        FxArgs args = FxArgs.builder().color("tint", new Rgb(80, 40, 160)).vector("direction", new Vec3(0.0D, 0.0D, 1.0D))
                .integer("length", 6).number("half", 1.25D).integer("ticks", 16).integer("hits", 2).build();
        Recorder first = draw(ExcavationBrewingCues::lacedSlam, 0, 16, args);
        Recorder later = draw(ExcavationBrewingCues::lacedSlam, 5, 16, args);

        assertTrue(first.heard("minecraft:entity.splash_potion.break"));
        assertTrue(first.meshes.size() >= 4);
        assertFalse(later.heard("minecraft:entity.splash_potion.break"));
    }

    @Test
    void theStripSteamsWithoutASound() {
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(1.0D, 0.0D, 0.0D)).integer("length", 6)
                .number("half", 1.25D).integer("ticks", 20).flag("strip", true).build();
        Recorder strip = draw(ExcavationBrewingCues::lacedSlam, 6, 20, args);

        assertTrue(strip.drawn() > 0);
        assertTrue(strip.sounds.isEmpty());
    }

    @Test
    void theSpoilMoteRisesAndTheOnsetBubbles() {
        Recorder mote = draw(ExcavationBrewingCues::steepedSpoil, 4, ExcavationBrewingCues.MOTE_TICKS, FxArgs.EMPTY);
        Recorder onset = draw(ExcavationBrewingCues::steepedSpoil, 0, ExcavationBrewingCues.MOTE_TICKS,
                FxArgs.builder().flag("onset", true).build());

        assertTrue(mote.drawn() > 0);
        assertTrue(mote.sounds.isEmpty());
        assertTrue(onset.heard("minecraft:block.brewing_stand.brew"));
    }

    @Test
    void theBladeDripsAndDissolvedRockSlumpsWithAHiss() {
        Recorder coat = draw(ExcavationBrewingCues::vitriol, 9, 600, FxArgs.builder().integer("ticks", 600).build());
        Recorder slump = draw(ExcavationBrewingCues::vitriol, 0, ExcavationBrewingCues.SLUMP_TICKS,
                FxArgs.builder().flag("dissolve", true).build());

        assertTrue(coat.drawn() > 0);
        assertTrue(slump.heard("minecraft:block.fire.extinguish"));
        assertTrue(slump.meshes.size() >= 4);
    }
}
