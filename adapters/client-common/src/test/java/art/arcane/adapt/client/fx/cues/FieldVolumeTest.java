package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldVolumeTest {
    private static final Vec3 FOOT = new Vec3(10.0D, 64.0D, 10.0D);
    private static final Vec3 FAR_AWAY = new Vec3(40.0D, 70.0D, 40.0D);
    private static final Id CHISEL = Id.adapt("textures/fx/chisel.png");

    private record Vertex(Vec3 at, int alpha, int rgb, Id texture) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final int groundCell;

        private Recorder(int groundCell) {
            this.groundCell = groundCell;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= groundCell ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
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
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(int age, int lifetime, boolean attached, FxArgs args) {
        return new CueKit(new Recorder(Integer.MIN_VALUE), age, lifetime, attached, FOOT, args, -1, null, new Random(3));
    }

    private static FxArgs field(String shape, double radius, double height) {
        return FxArgs.builder().number("radius", radius).number("height", height).text("shape", shape).build();
    }

    private static List<Vertex> frame() {
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF, batch.texture()));
            }
        }
        return points;
    }

    private static List<Vertex> drawn(FieldLookCues.FieldVolume volume, Vec3 viewer) {
        WorldMeshes.clear();
        volume.draw(viewer);
        return frame();
    }

    private static int strongest(List<Vertex> points) {
        int alpha = 0;
        for (Vertex point : points) {
            alpha = Math.max(alpha, point.alpha());
        }
        return alpha;
    }

    @Test
    void theVolumeFadesInOverSixTicksAndHolds() {
        int previous = -1;
        for (int age = 0; age <= 5; age++) {
            CueKit k = kit(age, 1, true, field("DOME", 3.0D, 3.0D));
            int alpha = strongest(drawn(FieldLookCues.FieldVolume.of(k), FAR_AWAY));
            assertTrue(alpha > previous, "age " + age);
            previous = alpha;
        }
        CueKit settled = kit(40, 1, true, field("DOME", 3.0D, 3.0D));
        assertEquals(previous, strongest(drawn(FieldLookCues.FieldVolume.of(settled), FAR_AWAY)), 1);
    }

    @Test
    void aFieldThatKnowsItsTicksFadesOutOverItsLastTen() {
        FxArgs args = FxArgs.builder(field("DOME", 3.0D, 3.0D)).integer("ticks", 100).build();
        CueKit full = kit(80, 1, true, args);
        int held = strongest(drawn(FieldLookCues.FieldVolume.of(full), FAR_AWAY));
        int previous = held;
        for (int age = 91; age <= 99; age++) {
            CueKit k = kit(age, 1, true, args);
            int alpha = strongest(drawn(FieldLookCues.FieldVolume.of(k), FAR_AWAY));
            assertTrue(alpha < previous, "age " + age);
            previous = alpha;
        }
        CueKit gone = kit(100, 1, true, args);
        assertEquals(0.0D, FieldLookCues.FieldVolume.of(gone).draw(FAR_AWAY).strength(), 1.0E-9D);
    }

    @Test
    void aTimedCueFadesOutOverTheLastTenTicksOfItsLifetime() {
        CueKit late = kit(75, 80, false, field("CYLINDER", 3.0D, 0.8D));
        CueKit middle = kit(40, 80, false, field("CYLINDER", 3.0D, 0.8D));

        assertTrue(FieldLookCues.FieldVolume.of(late).draw(FAR_AWAY).strength()
                < FieldLookCues.FieldVolume.of(middle).draw(FAR_AWAY).strength());
    }

    @Test
    void theFloorDiscLiesOnTheGroundUnderTheFieldWithinItsRadius() {
        CueKit k = kit(20, 1, true, field("DOME", 3.0D, 3.0D));
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).draw(FAR_AWAY);
        List<Vertex> points = frame();

        assertEquals(FOOT.y(), drawn.floor().y(), 0.05D);
        double lowest = Double.MAX_VALUE;
        for (Vertex point : points) {
            lowest = Math.min(lowest, point.at().y());
            double across = Math.hypot(point.at().x() - FOOT.x(), point.at().z() - FOOT.z());
            assertTrue(across <= 3.0D + 1.0E-3D, "outside the field: " + point.at());
        }
        assertEquals(drawn.floor().y(), lowest, 0.05D);
    }

    @Test
    void aSphereLaysItsFloorWhereItMeetsTheRealGroundAndNoneWhenTheGroundIsOutOfReach() {
        Vec3 center = FOOT.add(0.0D, 1.5D, 0.0D);
        CueKit low = new CueKit(new Recorder(62), 20, 1, true, center, field("SPHERE", 2.0D, 2.0D), -1, null, new Random(3));
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(low).draw(FAR_AWAY);
        double widest = 0.0D;
        for (Vertex point : frame()) {
            if (Math.abs(point.at().y() - 63.02D) < 1.0E-3D) {
                widest = Math.max(widest, Math.hypot(point.at().x() - center.x(), point.at().z() - center.z()));
            }
        }

        assertEquals(63.02D, drawn.floor().y(), 1.0E-6D);
        assertEquals(0.0D, widest, 1.0E-9D);
        CueKit near = new CueKit(new Recorder(63), 20, 1, true, center, field("SPHERE", 2.0D, 2.0D), -1, null, new Random(3));
        WorldMeshes.clear();
        FieldLookCues.FieldVolume.of(near).drift(FieldLookCues.FieldVolume.Drift.NONE).draw(FAR_AWAY);
        widest = 0.0D;
        for (Vertex point : frame()) {
            if (Math.abs(point.at().y() - 64.02D) < 1.0E-3D) {
                widest = Math.max(widest, Math.hypot(point.at().x() - center.x(), point.at().z() - center.z()));
            }
        }
        assertEquals(Math.sqrt(4.0D - 1.48D * 1.48D), widest, 0.05D);
    }

    @Test
    void aDomeNeverReachesBelowItsFloorAndACylinderNeverAboveItsHeight() {
        CueKit dome = kit(20, 1, true, field("DOME", 2.5D, 2.5D));
        for (Vertex point : drawn(FieldLookCues.FieldVolume.of(dome), FAR_AWAY)) {
            assertTrue(point.at().y() >= FOOT.y() - 1.0E-3D);
        }
        CueKit cylinder = kit(20, 1, true, field("CYLINDER", 3.0D, 1.5D));
        for (Vertex point : drawn(FieldLookCues.FieldVolume.of(cylinder), FAR_AWAY)) {
            assertTrue(point.at().y() <= FOOT.y() + 1.5D + 1.0E-3D, "above the cloud: " + point.at());
        }
    }

    @Test
    void aSphereShellIsCentredOnTheField() {
        CueKit k = kit(20, 1, true, field("SPHERE", 2.0D, 2.0D));
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).drift(FieldLookCues.FieldVolume.Drift.NONE).draw(FAR_AWAY);

        assertEquals(FOOT, drawn.center());
        double highest = -Double.MAX_VALUE;
        for (Vertex point : frame()) {
            highest = Math.max(highest, point.at().y());
        }
        assertEquals(FOOT.y() + 2.0D, highest, 0.05D);
    }

    @Test
    void aViewerInsideSeesOnlyTheFloorAndTheFarShell() {
        CueKit k = kit(20, 1, true, field("DOME", 4.0D, 4.0D));
        Vec3 eye = FOOT.add(-1.5D, 1.62D, 0.0D);
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).drift(FieldLookCues.FieldVolume.Drift.SMOKE).draw(eye);
        List<Vertex> points = frame();

        assertTrue(drawn.inside());
        assertFalse(points.isEmpty());
        Vec3 far = new Vec3(1.0D, 0.0D, 0.0D);
        for (Vertex point : points) {
            if (point.alpha() == 0 || point.at().y() < FOOT.y() + 0.1D) {
                continue;
            }
            assertTrue(point.at().subtract(eye).dot(far) > 0.5D, "near the viewer: " + point.at());
            assertTrue(point.at().distance(eye) > 1.5D, "at the eye: " + point.at());
        }
    }

    @Test
    void aViewerOutsideSeesTheWholeShellAndTheDrift() {
        CueKit k = kit(20, 1, true, field("DOME", 4.0D, 4.0D));
        int bare = drawn(FieldLookCues.FieldVolume.of(k).drift(FieldLookCues.FieldVolume.Drift.NONE), FAR_AWAY).size();
        List<Vertex> points = drawn(FieldLookCues.FieldVolume.of(k).drift(FieldLookCues.FieldVolume.Drift.SMOKE), FAR_AWAY);

        assertTrue(points.size() > bare);
        boolean west = false;
        boolean east = false;
        for (Vertex point : points) {
            if (point.at().y() > FOOT.y() + 1.0D) {
                west |= point.at().x() < FOOT.x() - 3.0D;
                east |= point.at().x() > FOOT.x() + 3.0D;
            }
        }
        assertTrue(west && east);
    }

    @Test
    void aViewerJustOutsideTheShellStillCountsAsInsideSoTheNearShellNeverMeetsTheEye() {
        CueKit k = kit(20, 1, true, field("SPHERE", 3.0D, 3.0D));

        assertTrue(FieldLookCues.FieldVolume.of(k).draw(FOOT.add(3.6D, 0.0D, 0.0D)).inside());
        assertFalse(FieldLookCues.FieldVolume.of(k).draw(FOOT.add(4.5D, 0.0D, 0.0D)).inside());
    }

    @Test
    void aLookCanStandTheVolumeAsASquatCylinderWhateverTheFieldSent() {
        CueKit k = kit(20, 80, false, FxArgs.builder().number("radius", 3.0D).build());
        double highest = -Double.MAX_VALUE;
        for (Vertex point : drawn(FieldLookCues.FieldVolume.of(k).cylinder(0.8D).drift(FieldLookCues.FieldVolume.Drift.NONE), FAR_AWAY)) {
            highest = Math.max(highest, point.at().y());
        }

        assertEquals(FOOT.y() + 0.8D, highest, 1.0E-3D);
    }

    @Test
    void aLookCanAskWhetherTheViewerIsInsideWithoutDrawing() {
        CueKit k = kit(20, 1, true, field("CYLINDER", 3.0D, 1.5D));
        WorldMeshes.clear();

        assertTrue(FieldLookCues.FieldVolume.of(k).inside(FOOT.add(1.0D, 1.62D, 0.0D)));
        assertFalse(FieldLookCues.FieldVolume.of(k).inside(FOOT.add(1.0D, 4.0D, 0.0D)));
        assertFalse(FieldLookCues.FieldVolume.of(k).inside(null));
        assertTrue(frame().isEmpty());
    }

    @Test
    void stoneDustDriftsAsSmallBlocksAndMovesSlowly() {
        FxArgs args = field("DOME", 3.0D, 3.0D);
        CueKit now = kit(30, 1, true, args);
        List<Vertex> first = drawn(FieldLookCues.FieldVolume.of(now).drift(FieldLookCues.FieldVolume.Drift.DUST), FAR_AWAY);
        CueKit next = kit(31, 1, true, args);
        List<Vertex> second = drawn(FieldLookCues.FieldVolume.of(next).drift(FieldLookCues.FieldVolume.Drift.DUST), FAR_AWAY);

        List<Vec3> before = new ArrayList<>();
        for (Vertex point : first) {
            if (point.texture().equals(CHISEL)) {
                before.add(point.at());
            }
        }
        List<Vec3> after = new ArrayList<>();
        for (Vertex point : second) {
            if (point.texture().equals(CHISEL)) {
                after.add(point.at());
            }
        }
        assertFalse(before.isEmpty());
        assertEquals(before.size(), after.size());
        for (Vec3 point : before) {
            double nearest = Double.MAX_VALUE;
            for (Vec3 moved : after) {
                nearest = Math.min(nearest, point.distance(moved));
            }
            assertTrue(nearest < 0.08D, "jumped: " + point);
        }
    }

    @Test
    void theShellAndFloorTakeTheirOwnTintsAndAlphas() {
        CueKit k = kit(40, 1, true, field("DOME", 3.0D, 3.0D));
        List<Vertex> points = drawn(FieldLookCues.FieldVolume.of(k).tint(0x16161D).floor(FieldLookCues.FieldVolume.SOFT, 0x8FB8E0, 0.3D)
                .shell(FieldLookCues.FieldVolume.SOFT, 0.25D).drift(FieldLookCues.FieldVolume.Drift.NONE), FAR_AWAY);

        boolean shell = false;
        boolean floor = false;
        for (Vertex point : points) {
            assertTrue(point.alpha() <= Math.round(0.3D * 255.0D) + 1);
            shell |= point.rgb() == 0x16161D;
            floor |= point.rgb() == 0x8FB8E0;
        }
        assertTrue(shell && floor);
    }

    @Test
    void theSharedVolumeLookReadsItsTintAlphaAndDriftFromTheField() {
        FxArgs args = FxArgs.builder(field("DOME", 3.0D, 3.0D)).color("tint", new Rgb(24, 22, 34))
                .number("alpha", 0.45D).text("drift", "cloud").build();
        CueKit k = kit(40, 1, true, args);
        WorldMeshes.clear();
        FieldLookCues.volumeLook(k, FAR_AWAY);
        List<Vertex> points = frame();

        assertFalse(points.isEmpty());
        assertTrue(strongest(points) <= Math.round(0.45D * 255.0D) + 1);
        for (Vertex point : points) {
            assertEquals(0x181622, point.rgb());
        }
    }

    @Test
    void aBrewCloudIsAVolumeInItsColourAtTheAlphaItWasOpenedWith() {
        FxArgs args = FxArgs.builder(field("CYLINDER", 3.0D, 1.5D)).color("color", new Rgb(22, 22, 29))
                .number("alpha", 0.25D).build();
        CueKit k = kit(40, 1, true, args);
        WorldMeshes.clear();
        FieldLookCues.brewCloud(k);
        List<Vertex> points = frame();

        assertFalse(points.isEmpty());
        assertTrue(strongest(points) <= Math.round(0.25D * 255.0D) + 1);
        for (Vertex point : points) {
            assertEquals(0x16161D, point.rgb());
        }
    }
}
