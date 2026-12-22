package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.BatchPoints;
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the Stealth leading Golemancy cues draw: where their pieces go and what they leave out. */
class StealthGolemancyCuesTest {
    private static final Id SKILL = Id.adapt("stealth");
    private static final Vec3 ANCHOR = new Vec3(10.5D, 65.0D, 10.5D);

    private record Piece(int tick, double reach, double height, int alpha) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Piece> pieces = new ArrayList<>();
        private final List<Id> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final Random random = new Random(11);
        private int tick;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", mesh);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                int alpha = 0;
                for (int color : batch.colors()) {
                    alpha = Math.max(alpha, color >>> 24);
                }
                for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                    pieces.add(new Piece(tick, Math.hypot(vertices[at] - ANCHOR.x(), vertices[at + 2] - ANCHOR.z()),
                            vertices[at + 1], alpha));
                }
            }
            WorldMeshes.clear();
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy,
                             double vz) {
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
        public Vec3 position(UUID id) {
            return null;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return Double.NaN;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        @Override
        public CueKit.Camera camera() {
            return null;
        }

        void play(CueSet.Drawing drawing, int lifetime, FxArgs args) {
            for (int age = 0; age < lifetime; age++) {
                tick = age;
                drawing.draw(new CueKit(this, age, lifetime, true, ANCHOR, args, 3, SKILL, random));
            }
        }

        double widest(int age) {
            return pieces.stream().filter((Piece one) -> one.tick() == age).mapToDouble(Piece::reach).max().orElse(0.0D);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueSet.Drawing drawing(String name) {
        SkillCues.registerAll();
        return ((CueSet.Coded) CueRuntime.coded().get(Id.adapt("stealth/" + name))).drawing();
    }

    @Test
    void theChestPlatesPartAndFadeAsYouEnter() {
        Recorder out = new Recorder();
        out.play(drawing("hollow_golem"), StealthGolemancyCues.HOLLOW_TICKS,
                FxArgs.builder().integer("phase", 0).number("height", 2.7D).vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build());

        assertFalse(out.pieces.isEmpty());
        assertTrue(out.widest(5) > out.widest(0));
        assertTrue(out.sounds.contains(Id.minecraft("block.anvil.step")));
        assertTrue(out.pieces.stream().allMatch((Piece one) -> one.height() > ANCHOR.y() + 0.5D && one.height() < ANCHOR.y() + 3.0D));
    }

    @Test
    void theExitRingOpensAtChestHeightWithAClank() {
        Recorder out = new Recorder();
        out.play(drawing("hollow_golem"), StealthGolemancyCues.HOLLOW_TICKS,
                FxArgs.builder().integer("phase", 2).number("height", 2.7D).vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build());

        assertTrue(out.widest(4) > out.widest(0));
        assertTrue(out.widest(4) < 1.6D);
        assertTrue(out.sounds.contains(Id.minecraft("entity.iron_golem.step")));
    }

    @Test
    void theRideLeaksSmokeFromTheJointsWithoutMeshesOrSound() {
        Recorder out = new Recorder();
        out.play(drawing("hollow_ride"), 20, FxArgs.builder().number("height", 2.7D)
                .vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build());

        assertTrue(out.pieces.isEmpty());
        assertTrue(out.sounds.isEmpty());
        assertFalse(out.particles.isEmpty());
    }

    @Test
    void theCoverFlashIsAGrayRingAndAThreadFromTheCreatureThatTurned() {
        Recorder out = new Recorder();
        out.play(drawing("golem_cover"), StealthGolemancyCues.COVER_TICKS,
                FxArgs.builder().number("height", 2.7D).vector("from", ANCHOR.add(6.0D, 0.0D, 0.0D)).build());

        assertTrue(out.pieces.stream().anyMatch((Piece one) -> one.reach() > 2.0D), "the thread reaches toward the creature");
        assertTrue(out.pieces.stream().anyMatch((Piece one) -> one.reach() < 1.2D), "the ring stays round the chest");
        assertTrue(out.sounds.contains(Id.minecraft("block.anvil.step")));
    }

    @Test
    void theFlankFlashesTheGolemsEyesThenBreaksGlass() {
        Recorder out = new Recorder();
        out.play(drawing("flanking_assassin"), StealthGolemancyCues.FLANK_TICKS,
                FxArgs.builder().number("height", 1.8D).vector("from", ANCHOR.add(3.0D, 2.0D, 0.0D)).build());

        assertTrue(out.pieces.stream().anyMatch((Piece one) -> one.tick() < 4 && one.reach() > 2.5D), "eyes flash early");
        assertTrue(out.pieces.stream().anyMatch((Piece one) -> one.tick() >= 4), "glass pieces fall later");
        assertTrue(out.sounds.contains(Id.minecraft("block.glass.break")));
    }
}
