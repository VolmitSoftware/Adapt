package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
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

/** Bloody Blade's wound and bleed beats: blood on the near side of the body and on the ground under it, nothing over the mob. */
class SwordsBleedCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Vec3 ANCHOR = FEET.add(0.0D, 1.0D, 0.0D);
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);

    private record Surface(int tick, List<Vec3> points) {
    }

    private record Drop(Vec3 at, Vec3 velocity) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Drop> drops = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private int tick;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.clear();
            WorldMeshes.show("probe", mesh);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                float[] vertices = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
                List<Vec3> points = new ArrayList<>();
                for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                    points.add(new Vec3(vertices[at], vertices[at + 1], vertices[at + 2]));
                }
                surfaces.add(new Surface(tick, points));
            }
            WorldMeshes.clear();
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drops.add(new Drop(new Vec3(x, y, z), new Vec3(vx, vy, vz)));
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
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return SOUTH;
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
        public double collisionTop(int x, int y, int z) {
            return y == 63 ? 1.0D : Double.NaN;
        }

        private List<Surface> at(int age) {
            return surfaces.stream().filter((Surface one) -> one.tick() == age).toList();
        }
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    private static Recorder run(CueSet.Drawing drawing, int lifetime, Vec3 anchor, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            sink.tick = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, anchor, args, 7, Id.adapt("swords"), new Random(3)));
        }
        return sink;
    }

    private static boolean onTheGroundUnderTheMob(Vec3 point) {
        return Math.abs(point.y() - (FEET.y() + 0.02D)) < 0.05D && Math.hypot(point.x() - FEET.x(), point.z() - FEET.z()) <= 0.7D;
    }

    private static FxArgs wound(int ticks) {
        return FxArgs.builder().vector("direction", SOUTH).integer("ticks", ticks).number("height", 1.1D).build();
    }

    private static double poolRadius(Recorder sink, int age) {
        return sink.at(age).stream().flatMap((Surface s) -> s.points().stream()).filter(SwordsBleedCuesTest::onTheGroundUnderTheMob)
                .mapToDouble((Vec3 p) -> Math.hypot(p.x() - FEET.x(), p.z() - FEET.z())).max().orElse(0.0D);
    }

    @Test
    void theBleedPoolIsATimerWideEnoughToReadAtEightBlocksThatShrinksAsTheBleedRunsOut() {
        Recorder sink = run(SwordsCues::bleed, 60, FEET, wound(60));

        double full = poolRadius(sink, 4);
        double half = poolRadius(sink, 30);
        double last = poolRadius(sink, 59);
        assertTrue(full >= 0.55D, "pool too small to read at 8 blocks: " + full);
        assertTrue(half < full - 0.1D && last < half - 0.1D, "pool does not run down: " + full + " " + half + " " + last);
        assertTrue(last > 0.3D * 0.85D, "pool gone before the bleed ends: " + last);
    }

    @Test
    void theBleedHitLeavesASmallNickOnTheNearSideAndAPoolUnderTheMobForItsWholeLife() {
        Recorder sink = run(SwordsCues::bleed, 46, FEET, wound(46));

        for (int age = 0; age < 46; age++) {
            assertTrue(sink.at(age).stream().anyMatch((Surface s) -> s.points().stream().allMatch(SwordsBleedCuesTest::onTheGroundUnderTheMob)),
                    "no pool under the mob at tick " + age);
        }
        List<Vec3> body = sink.surfaces.stream().flatMap((Surface s) -> s.points().stream())
                .filter((Vec3 p) -> p.y() > FEET.y() + 0.1D).toList();
        assertFalse(body.isEmpty());
        double minX = body.stream().mapToDouble(Vec3::x).min().orElseThrow();
        double maxX = body.stream().mapToDouble(Vec3::x).max().orElseThrow();
        double minY = body.stream().mapToDouble(Vec3::y).min().orElseThrow();
        double maxY = body.stream().mapToDouble(Vec3::y).max().orElseThrow();
        assertTrue(maxX - minX <= 0.3D && maxY - minY <= 0.3D, "the nick spreads over the body");
        assertTrue(body.stream().allMatch((Vec3 p) -> p.z() < FEET.z() - 0.2D), "the nick is not on the side facing the attacker");
        assertFalse(sink.sounds.contains(Id.minecraft("entity.player.attack.strong")));
        assertTrue(sink.drops.stream().allMatch((Drop d) -> d.velocity().y() <= 0.0D && d.velocity().z() >= -0.05D),
                "drops thrown up or back at the attacker");
    }

    @Test
    void aBleedBeatRunsADropDownAndStainsTheGroundUnderTheMob() {
        Recorder sink = run(SwordsHitCues::bleedPulse, 30, FEET.add(0.0D, 0.8D, 0.0D), FxArgs.EMPTY);

        assertFalse(sink.surfaces.isEmpty());
        assertTrue(sink.surfaces.stream().allMatch((Surface s) -> s.points().stream().allMatch(SwordsBleedCuesTest::onTheGroundUnderTheMob)));
        assertTrue(sink.drops.stream().allMatch((Drop d) -> d.velocity().y() < 0.0D));
    }
}
