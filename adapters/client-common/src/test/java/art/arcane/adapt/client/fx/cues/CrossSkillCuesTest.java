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
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shared drawing helpers one skill's lane adds for another skill's rows. */
class CrossSkillCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int GROUND_CELL = 63;

    private record Vertex(Vec3 at, int alpha, int rgb) {
    }

    private static final class Recorder implements CueKit.Sink {
        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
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

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Vec3 anchor, int age, int lifetime, FxArgs args) {
        return new CueKit(new Recorder(), age, lifetime, false, anchor, args, -1, Id.adapt("chronos"), new Random(5));
    }

    private static List<Vertex> frame() {
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF));
            }
        }
        return points;
    }

    private static List<Vertex> drawn(Runnable draw) {
        WorldMeshes.clear();
        draw.run();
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
    void theGhostKeepsItsProtectedAlphaAndTheOverloadDrawsFainter() {
        int protectedAlpha = strongest(drawn(() -> ChronosArt.ghost(kit(FEET, 0, 12, FxArgs.EMPTY), FEET, 1.8D, Vec3.ZERO)));
        int faint = strongest(drawn(() -> ChronosArt.ghost(kit(FEET, 0, 12, FxArgs.EMPTY), FEET, 1.8D, Vec3.ZERO, 0.35D)));

        assertTrue(protectedAlpha > 0);
        assertEquals(protectedAlpha / 2.0D, faint, 2.0D);
        assertEquals(strongest(drawn(() -> MeshArt.figure(kit(FEET, 0, 12, FxArgs.EMPTY), Shells.texture("chrono_ghost"), FEET,
                1.8D, Vec3.ZERO, 12, 0xFFF0CC, 0.7D))), protectedAlpha);
    }

    @Test
    void aHeldDialLiesStillAtItsRadiusAndStrength() {
        List<Vertex> first = drawn(() -> ChronosArt.heldDial(kit(FEET, 6, 40, FxArgs.EMPTY), 3, FEET, 0.6D, 0.5D));
        List<Vertex> later = drawn(() -> ChronosArt.heldDial(kit(FEET, 20, 40, FxArgs.EMPTY), 3, FEET, 0.6D, 0.5D));

        assertFalse(first.isEmpty());
        assertEquals(first.stream().map(Vertex::at).toList(), later.stream().map(Vertex::at).toList());
        double reach = 0.0D;
        for (Vertex point : first) {
            assertEquals(FEET.y() + 0.03D, point.at().y(), 1.0E-4D);
            reach = Math.max(reach, Math.hypot(point.at().x() - FEET.x(), point.at().z() - FEET.z()));
        }
        assertEquals(0.6D, reach, 0.01D);
        assertEquals(Math.round(0.5D * 255), strongest(first), 1);
    }

    @Test
    void theStasisLookLocksHoldsAndReleasesBeforeItsLifetimeEnds() {
        int lifetime = 60;
        int held = strongest(drawn(() -> ChronosFieldCues.stasis(kit(FEET, 30, lifetime, FxArgs.EMPTY), FEET, 1.5D, 30, 1.0D)));
        int releasing = strongest(drawn(() -> ChronosFieldCues.stasis(kit(FEET, 55, lifetime, FxArgs.EMPTY), FEET, 1.5D, 55, 1.0D)));
        int last = strongest(drawn(() -> ChronosFieldCues.stasis(kit(FEET, 59, lifetime, FxArgs.EMPTY), FEET, 1.5D, 59, 1.0D)));

        assertTrue(held > 0);
        assertTrue(releasing < held, releasing + " < " + held);
        assertTrue(last <= releasing);
        assertTrue(ChronosFieldCues.STASIS_SLOTS > 0);
    }

    @Test
    void novaDrawsTheSplintersUnderItsSplash() {
        FxArgs args = FxArgs.builder().number("radius", 5.0D).build();
        for (int age = 0; age < 10; age++) {
            int tick = age;
            List<Vertex> nova = drawn(() -> TragOulRowCues.nova(kit(FEET, tick, 14, args)));
            List<Vertex> splinters = drawn(() -> TragOulCues.splinters(kit(FEET, tick, 14, args), 0, 5.0D, TragOulArt.BLOOD,
                    TragOulArt.IVORY));

            assertTrue(new HashSet<>(nova).containsAll(splinters), "age " + age);
        }
    }

    @Test
    void splintersTakeTheirOwnColours() {
        List<Vertex> drawn = drawn(() -> TragOulCues.splinters(kit(FEET, 4, 14, FxArgs.EMPTY), 6, 4.0D, 0x123456, 0x654321));

        assertTrue(drawn.stream().anyMatch((Vertex point) -> point.rgb() == 0x123456));
        assertTrue(drawn.stream().anyMatch((Vertex point) -> point.rgb() == 0x654321));
    }

    @Test
    void aSplashTongueDrawsInsideItsWindowOnly() {
        assertFalse(drawn(() -> BrewDrops.splash(kit(FEET, 2, 12, FxArgs.EMPTY), 0, 0x8A4AB0, new Vec3(0.3D, 0.6D, 0.1D), 0.6D, 0, 8))
                .isEmpty());
        assertTrue(drawn(() -> BrewDrops.splash(kit(FEET, 9, 12, FxArgs.EMPTY), 0, 0x8A4AB0, new Vec3(0.3D, 0.6D, 0.1D), 0.6D, 0, 8))
                .isEmpty());
    }

    @Test
    void theGatherFoldStandsUprightAndDrawsBack() {
        Vec3 low = RiftFolds.GATHER.fold(0.0D, 0.5D);
        Vec3 high = RiftFolds.GATHER.fold(1.0D, 0.5D);
        Vec3 middleEarly = RiftFolds.GATHER.fold(0.5D, 0.1D);
        Vec3 middleLate = RiftFolds.GATHER.fold(0.5D, 0.9D);

        assertEquals(-0.5D, low.y(), 1.0E-9D);
        assertEquals(0.5D, high.y(), 1.0E-9D);
        assertTrue(middleLate.z() < middleEarly.z());
        assertEquals(12, RiftFolds.GATHER.ticks);
    }

    @Test
    void theVoidCompostFoldIsALevelOvalThatOpensAndPinchesShut() {
        for (double u = 0.0D; u <= 1.0D; u += 0.125D) {
            assertEquals(0.0D, RiftFolds.VOID_COMPOST.fold(u, 0.0D).length(), 1.0E-9D);
            assertEquals(0.0D, RiftFolds.VOID_COMPOST.fold(u, 1.0D).length(), 1.0E-9D);
            Vec3 open = RiftFolds.VOID_COMPOST.fold(u, 0.5D);
            assertEquals(0.0D, open.y(), 1.0E-9D);
            assertEquals(1.0D, open.x() * open.x() / 0.25D + open.z() * open.z() / 0.09D, 1.0E-9D);
        }
        assertEquals(12, RiftFolds.VOID_COMPOST.ticks);
    }

    @Test
    void aTintedRopeTakesItsTintAndThePlainRopeStaysWhite() {
        Vec3 to = FEET.add(3.0D, 0.0D, 0.0D);
        List<Vertex> tinted = drawn(() -> GearMeshes.rope(kit(FEET, 0, 10, FxArgs.EMPTY), 0, FEET, to, 0.3D, 0.05D, 0.9D, 0x8A6A4A));
        List<Vertex> plain = drawn(() -> GearMeshes.rope(kit(FEET, 0, 10, FxArgs.EMPTY), 0, FEET, to, 0.3D, 0.05D, 0.9D));

        assertFalse(tinted.isEmpty());
        assertTrue(tinted.stream().allMatch((Vertex point) -> point.rgb() == 0x8A6A4A));
        assertTrue(plain.stream().allMatch((Vertex point) -> point.rgb() == 0xFFFFFF));
    }

    @Test
    void flakeColourFollowsTheArmourMaterialAndFallsBackToHide() {
        assertEquals(0xC8CCD0, AxesArt.flakeColour(Id.minecraft("iron_chestplate")));
        assertEquals(0x9A9EA4, AxesArt.flakeColour(Id.minecraft("chainmail_leggings")));
        assertEquals(0xE8C04A, AxesArt.flakeColour(Id.minecraft("golden_helmet")));
        assertEquals(0x5FD6D0, AxesArt.flakeColour(Id.minecraft("diamond_boots")));
        assertEquals(0x4A4448, AxesArt.flakeColour(Id.minecraft("netherite_chestplate")));
        assertEquals(0xC47A48, AxesArt.flakeColour(Id.minecraft("copper_chestplate")));
        assertEquals(0x8A6A4A, AxesArt.flakeColour(Id.minecraft("leather_chestplate")));
        assertEquals(0x4A8A4A, AxesArt.flakeColour(Id.minecraft("turtle_helmet")));
        assertEquals(AxesArt.HIDE, AxesArt.flakeColour(null));
        assertEquals(AxesArt.HIDE, AxesArt.flakeColour(Id.minecraft("elytra")));
    }

    @Test
    void flakeCountIsTwoPlusTheStacksGainedCappedAtSix() {
        assertEquals(0, AxesArt.flakeCount(0));
        assertEquals(3, AxesArt.flakeCount(1));
        assertEquals(6, AxesArt.flakeCount(4));
        assertEquals(6, AxesArt.flakeCount(9));
    }

    @Test
    void flakesLeaveTowardTheStrikerRestOnTheGroundAndFadeByTickFourteen() {
        Vec3 from = FEET.add(4.0D, 0.0D, 0.0D);
        Vec3 at = AxesArt.struckPoint(FEET, 1.8D, from);
        assertEquals(FEET.add(0.3D, 1.08D, 0.0D), at);

        List<Vertex> leaving = drawn(() -> AxesArt.armorFlakes(kit(FEET, 2, 15, FxArgs.EMPTY), 0, at, Id.minecraft("iron_chestplate"), from, 2));
        assertFalse(leaving.isEmpty());
        assertTrue(leaving.stream().allMatch((Vertex point) -> point.rgb() != 0 && point.at().x() > FEET.x()));

        List<Vertex> resting = drawn(() -> AxesArt.armorFlakes(kit(FEET, 12, 15, FxArgs.EMPTY), 0, at, null, from, 2));
        assertFalse(resting.isEmpty());
        assertTrue(resting.stream().allMatch((Vertex point) -> point.at().y() > 63.95D && point.at().y() < 64.25D));
        assertTrue(resting.stream().filter((Vertex point) -> point.at().y() < 64.06D).count() > resting.size() / 2);
        assertTrue(strongest(resting) < 255);
        assertTrue(drawn(() -> AxesArt.armorFlakes(kit(FEET, 14, 15, FxArgs.EMPTY), 0, at, null, from, 2)).isEmpty());
        assertTrue(drawn(() -> AxesArt.armorFlakes(kit(FEET, 2, 15, FxArgs.EMPTY), 0, at, null, from, 0)).isEmpty());
    }

    @Test
    void theSmokeBodyStandsAsADomeOnTheGroundAndASphereInTheAir() {
        FxArgs field = FxArgs.builder().number("radius", 3.0D).integer("ticks", 200).build();
        List<Vertex> grounded = drawn(() -> StealthCues.smokeBody(kit(FEET, 20, 200, field)));
        Vec3 high = FEET.add(0.0D, 3.0D, 0.0D);
        List<Vertex> aloft = drawn(() -> StealthCues.smokeBody(kit(high, 20, 200, field)));

        assertFalse(grounded.isEmpty());
        assertTrue(grounded.stream().allMatch((Vertex point) -> point.at().y() >= FEET.y() - 0.05D));
        assertTrue(aloft.stream().anyMatch((Vertex point) -> point.at().y() < high.y() - 1.0D));
    }

    @Test
    void theSmokeBodySwellsOverItsFirstEightTicks() {
        assertEquals(0.3D, StealthCues.smokeGrowth(0), 1.0E-9D);
        assertEquals(1.0D, StealthCues.smokeGrowth(8), 1.0E-9D);
        assertEquals(1.0D, StealthCues.smokeGrowth(40), 1.0E-9D);
        assertTrue(StealthCues.smokeGrowth(4) > 0.3D && StealthCues.smokeGrowth(4) < 1.0D);
    }
}
