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

/** What the Stealth leading Hunter cues draw: the ramp ring, the decoy tether and the panic beads. */
class StealthHunterCuesTest {
    private static final Id SKILL = Id.adapt("stealth");
    private static final Vec3 ANCHOR = new Vec3(10.5D, 65.0D, 10.5D);

    private record Piece(int tick, double x, double y, double z, int alpha) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Piece> pieces = new ArrayList<>();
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
                    pieces.add(new Piece(tick, vertices[at], vertices[at + 1], vertices[at + 2], alpha));
                }
            }
            WorldMeshes.clear();
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy,
                             double vz) {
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
            return y == 63 ? 1.0D : Double.NaN;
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

        double nearest(int age, Vec3 to) {
            return pieces.stream().filter((Piece one) -> one.tick() == age)
                    .mapToDouble((Piece one) -> new Vec3(one.x(), one.y(), one.z()).subtract(to).lengthSquared())
                    .min().orElse(Double.MAX_VALUE);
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
    void theRampRingFlaresAndTheBloodTrailReachesFromTheLastTarget() {
        Recorder out = new Recorder();
        Vec3 from = ANCHOR.add(-4.0D, 0.0D, 0.0D);
        out.play(drawing("stalkers_ramp"), StealthHunterCues.RAMP_TICKS,
                FxArgs.builder().vector("from", from).number("stacks", 6).number("cap", 6).build());

        assertFalse(out.pieces.isEmpty());
        assertTrue(out.nearest(StealthHunterCues.RAMP_TICKS - 4, from.add(0.0D, 1.0D, 0.0D)) < 2.0D);
        assertTrue(out.sounds.contains(Id.minecraft("entity.player.attack.crit")));
    }

    @Test
    void theRampCueWithoutAPriorTargetStillDrawsTheRing() {
        Recorder out = new Recorder();
        out.play(drawing("stalkers_ramp"), StealthHunterCues.RAMP_TICKS, FxArgs.EMPTY);

        assertFalse(out.pieces.isEmpty());
    }

    @Test
    void theTetherPulsesFromTheDecoyToThePlayer() {
        Recorder out = new Recorder();
        Vec3 to = ANCHOR.add(0.0D, 0.0D, 5.0D);
        out.play(drawing("borrowed_bruises"), StealthHunterCues.TETHER_TICKS, FxArgs.builder().vector("to", to).build());

        assertFalse(out.pieces.isEmpty());
        assertTrue(out.pieces.stream().anyMatch((Piece one) -> one.z() > ANCHOR.z() + 3.0D));
        assertTrue(out.sounds.contains(Id.minecraft("entity.player.hurt")));
    }

    @Test
    void theBeadsFallAndStayBelowTheCreatureOnceTheyLand() {
        Recorder out = new Recorder();
        out.play(drawing("wounded_prey"), StealthHunterCues.PANIC_TICKS, FxArgs.EMPTY);

        assertFalse(out.pieces.isEmpty());
        assertTrue(out.pieces.stream().allMatch((Piece one) -> one.y() < ANCHOR.y() + 1.2D));
        assertTrue(out.sounds.contains(Id.minecraft("entity.wolf.whine")));
    }
}
