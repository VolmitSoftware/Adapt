package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnarmedCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final int GROUND_CELL = 63;
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final double EYE = 1.62D;

    private static final class Recorder implements CueKit.Sink {
        private final boolean firstPerson;
        private final CueKit.Camera camera;
        private final List<String> sounds = new ArrayList<>();
        private int particles;

        Recorder(boolean firstPerson, CueKit.Camera camera) {
            this.firstPerson = firstPerson;
            this.camera = camera;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound.toString());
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

        @Override
        public CueKit.Camera camera() {
            return camera;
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

    private static Recorder third() {
        return new Recorder(false, null);
    }

    private static Recorder firstPerson() {
        Vec3 eye = FEET.add(0.0D, EYE, 0.0D);
        return new Recorder(true, new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, true));
    }

    private static List<Vec3> drawn(Recorder sink, Vec3 anchor, int age, int lifetime, FxArgs args, Consumer<CueKit> drawing) {
        WorldMeshes.clear();
        drawing.accept(new CueKit(sink, age, lifetime, true, anchor, args, -1, Id.adapt("unarmed"), new Random(5)));
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static int strongestAlpha() {
        int strongest = 0;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            for (int colour : batch.colors()) {
                strongest = Math.max(strongest, colour >>> 24);
            }
        }
        return strongest;
    }

    private static double farthest(List<Vec3> points, Vec3 from) {
        double far = 0.0D;
        for (Vec3 point : points) {
            far = Math.max(far, point.subtract(from).length());
        }
        return far;
    }

    @Test
    void theComboMarkStandsClearOfTheBodyOnTheAttackersSide() {
        Vec3 belly = FEET.add(0.0D, 0.9D, 0.0D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).build();
        List<Vec3> points = drawn(third(), belly, 2, 7, args, (CueKit k) -> UnarmedCues.meter(k, new Rgb(230, 200, 120), 36.0D));
        assertFalse(points.isEmpty());
        assertTrue(points.stream().allMatch((Vec3 point) -> point.z() > FEET.z() + 0.35D && point.z() < FEET.z() + 0.55D));
        assertTrue(points.stream().allMatch((Vec3 point) -> Math.abs(point.x() - FEET.x()) < 0.3D));
    }

    @Test
    void thePlagueSeedThrowsThreeDropsAndNoParticles() {
        Recorder sink = third();
        Vec3 chest = FEET.add(0.0D, 1.1D, -0.3D);
        FxArgs args = FxArgs.builder().integer("index", 0).vector("direction", SOUTH).build();
        assertFalse(drawn(sink, chest, 2, UnarmedPairCues.SEED_TICKS, args, UnarmedPairCues::plagueSeed).isEmpty());
        assertEquals(0, sink.particles);
    }

    @Test
    void thePlagueSeedDropsComeToRestOnTheGround() {
        Vec3 chest = FEET.add(0.0D, 1.1D, -0.3D);
        FxArgs args = FxArgs.builder().integer("index", 0).vector("direction", SOUTH).build();
        List<Vec3> late = drawn(third(), chest, 18, UnarmedPairCues.SEED_TICKS, args, UnarmedPairCues::plagueSeed);
        assertFalse(late.isEmpty());
        for (Vec3 point : late) {
            assertTrue(point.y() < FEET.y() + 0.2D, point.toString());
        }
    }

    @Test
    void onlyTheFirstThreeSeedsDrip() {
        Recorder early = third();
        drawn(early, FEET.add(0.0D, 1.0D, 0.0D), 0, 30, FxArgs.builder().integer("index", 2).build(), UnarmedPairCues::plagueSeed);
        Recorder late = third();
        drawn(late, FEET.add(0.0D, 1.0D, 0.0D), 0, 30, FxArgs.builder().integer("index", 3).build(), UnarmedPairCues::plagueSeed);
        assertEquals(List.of("minecraft:block.pointed_dripstone.drip_lava"), early.sounds);
        assertTrue(late.sounds.isEmpty());
    }

    @Test
    void theSpreadLiesOnTheGroundAndOnlyTheFirstIsHeard() {
        Recorder first = third();
        FxArgs args = FxArgs.builder().vector("to", FEET.add(4.0D, 0.0D, 3.0D)).flag("first", true).build();
        drawn(first, FEET, 0, 10, args, UnarmedPairCues::plagueSpread);
        List<Vec3> points = drawn(third(), FEET, 5, 10, args, UnarmedPairCues::plagueSpread);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertEquals(FEET.y() + 0.15D, point.y(), 0.2D);
        }
        assertEquals(List.of("minecraft:block.sculk.spread"), first.sounds);
        Recorder later = third();
        drawn(later, FEET, 0, 10, FxArgs.builder().vector("to", FEET.add(4.0D, 0.0D, 3.0D)).build(), UnarmedPairCues::plagueSpread);
        assertTrue(later.sounds.isEmpty());
    }

    @Test
    void theSpreadFadesRightUnderTheCamera() {
        FxArgs args = FxArgs.builder().vector("to", FEET.add(0.0D, -1.0D, 0.6D)).build();
        Vec3 low = FEET.add(0.0D, -0.6D, 0.0D);
        Recorder sink = new Recorder(false, new CueKit.Camera(new UiCamera(FEET.x(), FEET.y(), FEET.z(), 0.0F, 0.0F, 70.0D),
                1920, 1080, false));
        drawn(sink, low, 5, 10, args, UnarmedPairCues::plagueSpread);
        int near = strongestAlpha();
        drawn(third(), low, 5, 10, args, UnarmedPairCues::plagueSpread);
        assertTrue(near < strongestAlpha(), near + " " + strongestAlpha());
    }

    @Test
    void theUpdraftRingBlowsUnderTheFeetAndTheDentSitsOnTheContact() {
        Vec3 contact = FEET.add(0.0D, 1.2D, 1.0D);
        FxArgs args = FxArgs.builder().vector("contact", contact).vector("direction", SOUTH).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, FEET, 0, 10, args, UnarmedPairCues::updraftKnuckles);
        assertTrue(points.stream().anyMatch((Vec3 point) -> Math.abs(point.y() - FEET.y()) < 0.2D));
        assertTrue(points.stream().anyMatch((Vec3 point) -> point.subtract(contact).length() < 0.3D));
        assertEquals(List.of("minecraft:entity.player.attack.strong", "minecraft:entity.breeze.jump"), sink.sounds);
        FxArgs lifted = FxArgs.builder().vector("contact", contact).vector("direction", SOUTH).flag("lifted", true).build();
        assertTrue(drawn(third(), FEET, 3, 10, lifted, UnarmedPairCues::updraftKnuckles).size()
                > drawn(third(), FEET, 3, 10, args, UnarmedPairCues::updraftKnuckles).size());
    }

    @Test
    void theHookSlideStreakLiesOnTheGroundUnderTheSweptCreature() {
        Vec3 contact = FEET.add(0.0D, 1.0D, 1.0D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).number("floor", -1.0D).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, contact, 0, 10, args, UnarmedPairCues::hookSlide);
        assertTrue(points.stream().anyMatch((Vec3 point) -> Math.abs(point.y() - FEET.y()) < 0.1D));
        assertTrue(points.stream().anyMatch((Vec3 point) -> point.subtract(contact).length() < 0.4D));
        assertEquals(List.of("minecraft:entity.player.attack.knockback"), sink.sounds);
    }

    @Test
    void theRunningCountDrawsAtTheHandAndTheRingFollowsTheCombo() {
        FxArgs low = FxArgs.builder().integer("stacks", 1).integer("cap", 7).build();
        FxArgs full = FxArgs.builder().integer("stacks", 7).integer("cap", 7).build();
        Recorder sink = third();
        List<Vec3> small = drawn(sink, FEET, 2, 8, low, UnarmedPairCues::runningCount);
        List<Vec3> large = drawn(third(), FEET, 2, 8, full, UnarmedPairCues::runningCount);
        assertFalse(small.isEmpty());
        assertTrue(small.stream().allMatch((Vec3 point) -> point.y() > FEET.y() + 0.7D && point.y() < FEET.y() + 1.3D));
        assertNotEquals(small, large);
        assertTrue(drawn(sink, FEET, 0, 8, low, UnarmedPairCues::runningCount).size() > 0);
        assertEquals(List.of("minecraft:ui.button.click"), sink.sounds);
    }

    @Test
    void theRunningCountRingFacesAnOnlookerAndStaysSmallForTheActor() {
        FxArgs full = FxArgs.builder().integer("stacks", 7).integer("cap", 7).build();
        Vec3 beside = FEET.add(4.0D, 1.0D, 0.5D);
        Recorder onlooker = new Recorder(false, new CueKit.Camera(
                new UiCamera(beside.x(), beside.y(), beside.z(), 90.0F, 0.0F, 70.0D), 1920, 1080, false));
        assertEquals(0.9D, spanAcross(drawn(onlooker, FEET, 2, 8, full, UnarmedPairCues::runningCount), SOUTH), 0.02D);

        List<Vec3> own = drawn(new Recorder(true, null), FEET, 2, 8, full, UnarmedPairCues::runningCount);
        assertEquals(0.36D, spanAcross(own, new Vec3(1.0D, 0.0D, 0.0D)), 0.02D);
    }

    /** How far the drawn points spread along {@code direction}. */
    private static double spanAcross(List<Vec3> points, Vec3 direction) {
        double low = points.stream().mapToDouble((Vec3 point) -> point.dot(direction)).min().orElseThrow();
        double high = points.stream().mapToDouble((Vec3 point) -> point.dot(direction)).max().orElseThrow();
        return high - low;
    }

    @Test
    void theBrickRingRisesOnTheGroundAtItsRadius() {
        FxArgs args = FxArgs.builder().number("radius", 4.0D).integer("height", 3).integer("build", 4).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, FEET, 1, UnarmedArchitectCues.RING_TICKS, args, UnarmedArchitectCues::brickRing);
        assertTrue(points.stream().anyMatch((Vec3 point) -> Math.abs(CueKit.flat(point.subtract(FEET)).length() - 4.0D) < 0.3D
                && Math.abs(point.y() - FEET.y()) < 0.1D));
        assertTrue(points.stream().anyMatch((Vec3 point) -> point.y() > FEET.y() + 0.5D));
        assertTrue(points.stream().allMatch((Vec3 point) -> CueKit.flat(point.subtract(FEET)).length() < 4.6D));
        drawn(sink, FEET, 0, UnarmedArchitectCues.RING_TICKS, args, UnarmedArchitectCues::brickRing);
        drawn(sink, FEET, 2, UnarmedArchitectCues.RING_TICKS, args, UnarmedArchitectCues::brickRing);
        assertEquals(List.of("minecraft:block.amethyst_block.place", "minecraft:block.stone.place"), sink.sounds);
    }

    @Test
    void theBackstopSheetRisesAcrossTheFacingAndWidensWithTheWall() {
        FxArgs narrow = FxArgs.builder().vector("direction", SOUTH).integer("width", 5).integer("height", 3).build();
        FxArgs wide = FxArgs.builder().vector("direction", SOUTH).integer("width", 7).integer("height", 3).build();
        Recorder sink = third();
        List<Vec3> five = drawn(sink, FEET, 3, UnarmedArchitectCues.WALL_TICKS, narrow, UnarmedArchitectCues::backstop);
        List<Vec3> seven = drawn(third(), FEET, 3, UnarmedArchitectCues.WALL_TICKS, wide, UnarmedArchitectCues::backstop);
        assertTrue(five.stream().anyMatch((Vec3 point) -> point.y() > FEET.y() + 1.0D));
        assertTrue(farthest(seven, FEET) > farthest(five, FEET));
        assertTrue(five.stream().allMatch((Vec3 point) -> Math.abs(point.z() - (FEET.z() + 0.5D)) < 0.2D));
        drawn(sink, FEET, 0, UnarmedArchitectCues.WALL_TICKS, narrow, UnarmedArchitectCues::backstop);
        drawn(sink, FEET, 1, UnarmedArchitectCues.WALL_TICKS, narrow, UnarmedArchitectCues::backstop);
        assertEquals(List.of("minecraft:block.amethyst_block.place", "minecraft:block.stone.place"), sink.sounds);
    }

    @Test
    void theHardWallsImpactOpensOnTheStruckFace() {
        Vec3 face = FEET.add(0.0D, 1.0D, 1.0D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).id("block", Id.minecraft("oak_planks")).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, face, 0, UnarmedArchitectCues.SLAM_TICKS, args, UnarmedArchitectCues::hardWalls);
        assertFalse(points.isEmpty());
        assertTrue(points.stream().allMatch((Vec3 point) -> point.subtract(face).length() < 0.8D));
        assertTrue(points.stream().allMatch((Vec3 point) -> Math.abs(point.z() - face.z()) < 0.1D));
        drawn(sink, face, 1, UnarmedArchitectCues.SLAM_TICKS, args, UnarmedArchitectCues::hardWalls);
        assertEquals(List.of("minecraft:block.stone.break", "minecraft:entity.player.attack.crit"), sink.sounds);
    }

    @Test
    void theKnifeHandArcSwingsAtTheHipsAndReachesAsFarAsTheCleave() {
        Vec3 contact = FEET.add(0.0D, 1.0D, 1.5D);
        FxArgs near = FxArgs.builder().vector("contact", contact).vector("direction", SOUTH).number("reach", 1.5D).integer("struck", 1).build();
        FxArgs far = FxArgs.builder().vector("contact", contact).vector("direction", SOUTH).number("reach", 4.0D).integer("struck", 4).build();
        Recorder sink = third();
        List<Vec3> close = drawn(sink, FEET, 2, UnarmedAxesCues.KNIFE_TICKS, near, UnarmedAxesCues::knifeHand);
        List<Vec3> wide = drawn(third(), FEET, 2, UnarmedAxesCues.KNIFE_TICKS, far, UnarmedAxesCues::knifeHand);
        assertFalse(close.isEmpty());
        assertTrue(farthest(wide, FEET) > farthest(close, FEET));
        assertTrue(wide.stream().allMatch((Vec3 point) -> point.y() > FEET.y() + 0.5D && point.y() < FEET.y() + 1.5D));
        drawn(sink, FEET, 0, UnarmedAxesCues.KNIFE_TICKS, near, UnarmedAxesCues::knifeHand);
        assertEquals(List.of("minecraft:item.axe.strip"), sink.sounds);
    }

    @Test
    void theBarkPlunderFlakesDriftFromTheTargetToTheChest() {
        Vec3 contact = FEET.add(0.0D, 1.2D, 2.0D);
        Vec3 chest = FEET.add(0.0D, 1.2D, 0.0D);
        FxArgs args = FxArgs.builder().vector("to", chest).number("gained", 2.0D).number("held", 6.0D).build();
        Recorder sink = third();
        List<Vec3> early = drawn(sink, contact, 1, UnarmedAxesCues.PLUNDER_TICKS, args, UnarmedAxesCues::barkPlunder);
        List<Vec3> late = drawn(sink, contact, 5, UnarmedAxesCues.PLUNDER_TICKS, args, UnarmedAxesCues::barkPlunder);
        assertFalse(early.isEmpty());
        assertTrue(late.stream().anyMatch((Vec3 point) -> point.subtract(chest).length() < 0.6D));
        assertTrue(late.stream().allMatch((Vec3 point) -> point.z() > FEET.z() - 0.6D && point.z() < contact.z() + 0.6D));
        drawn(sink, contact, 4, UnarmedAxesCues.PLUNDER_TICKS, args, UnarmedAxesCues::barkPlunder);
        assertEquals(List.of("minecraft:item.armor.equip_leather"), sink.sounds);
    }

    @Test
    void theChoppingBlockSplitRunsAlongTheGroundDownTheThrow() {
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).number("length", 8.0D).number("width", 1.5D)
                .id("block", Id.minecraft("grass_block")).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, FEET, 6, UnarmedAxesCues.CRACK_TICKS, args, UnarmedAxesCues::choppingBlock);
        assertTrue(points.stream().anyMatch((Vec3 point) -> point.z() > FEET.z() + 7.5D));
        assertTrue(points.stream().allMatch((Vec3 point) -> Math.abs(point.y() - FEET.y()) < 0.1D));
        assertTrue(points.stream().allMatch((Vec3 point) -> Math.abs(point.x() - FEET.x()) < 1.0D && point.z() > FEET.z() - 1.0D));
        drawn(sink, FEET, 0, UnarmedAxesCues.CRACK_TICKS, args, UnarmedAxesCues::choppingBlock);
        drawn(sink, FEET, 1, UnarmedAxesCues.CRACK_TICKS, args, UnarmedAxesCues::choppingBlock);
        assertTrue(sink.particles > 0);
        assertEquals(List.of("minecraft:entity.generic.explode", "minecraft:item.axe.scrape"), sink.sounds);
    }

    @Test
    void theFirstPersonParryStaysOutOfTheCentreOfView() {
        Recorder sink = firstPerson();
        FxArgs args = FxArgs.builder().number("dx", 0.0D).number("dy", 0.0D).number("dz", 2.0D).build();
        List<Vec3> points = drawn(sink, FEET, 2, 8, args, UnarmedPairCues::ironParry);
        assertFalse(points.isEmpty());
        Vec3 eye = FEET.add(0.0D, EYE, 0.0D);
        Vec3 centre = Vec3.ZERO;
        for (Vec3 point : points) {
            Vec3 out = point.subtract(eye);
            double below = Math.toDegrees(Math.atan2(-out.y(), out.z()));
            double beside = Math.toDegrees(Math.atan2(Math.abs(out.x()), out.z()));
            assertTrue(below > 12.0D || beside > 17.0D, "below " + below + " beside " + beside);
            centre = centre.add(point);
        }
        assertTrue(centre.multiply(1.0D / points.size()).subtract(eye).length() >= 1.5D);
        assertTrue(sink.particles <= 3);
    }

    @Test
    void theThirdPersonParrySitsAtTheForearmTowardTheAttacker() {
        FxArgs args = FxArgs.builder().number("dx", 0.0D).number("dy", 0.0D).number("dz", 2.0D).build();
        Recorder sink = third();
        List<Vec3> points = drawn(sink, FEET, 2, 8, args, UnarmedPairCues::ironParry);
        Vec3 contact = FEET.add(0.0D, 1.2D, 0.45D);
        int near = 0;
        for (Vec3 point : points) {
            if (point.subtract(contact).length() < 0.6D) {
                near++;
            }
        }
        assertTrue(near > points.size() / 2, near + " of " + points.size());
        assertTrue(sink.particles <= 3);
    }

    @Test
    void theRiposteWrapIsNotDrawnInFirstPerson() {
        FxArgs args = FxArgs.builder().integer("ticks", 60).build();
        assertTrue(drawn(firstPerson(), FEET, 4, 60, args, UnarmedPairCues::riposteWrap).isEmpty());
        assertFalse(drawn(third(), FEET, 4, 60, args, UnarmedPairCues::riposteWrap).isEmpty());
    }

    @Test
    void theRetortRingIsSmallAndGoneByTickFive() {
        Vec3 hit = FEET.add(0.0D, 1.1D, 2.0D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).build();
        assertTrue(farthest(drawn(third(), hit, 3, 6, args, UnarmedPairCues::ironRetort), hit) < 0.225D);
        drawn(third(), hit, 5, 6, args, UnarmedPairCues::ironRetort);
        assertEquals(0, strongestAlpha());
    }

    @Test
    void theHungShellHoldsUntilTheDropAndThenShatters() {
        FxArgs args = FxArgs.builder().integer("hold", 20).integer("ticks", 28).number("height", 1.95D).build();
        List<Vec3> holding = drawn(third(), FEET, 19, 28, args, UnarmedPairCues::hung);
        assertTrue(farthest(holding, FEET.add(0.0D, 0.975D, 0.0D)) > 1.1D);
        List<Vec3> dropped = drawn(third(), FEET, 21, 28, args, UnarmedPairCues::hung);
        assertFalse(dropped.isEmpty());
        assertTrue(dropped.size() < holding.size());
    }

    @Test
    void theHungDropIsHeardOnTheHoldTick() {
        Recorder sink = third();
        drawn(sink, FEET, 20, 28, FxArgs.builder().integer("hold", 20).integer("ticks", 28).build(), UnarmedPairCues::hung);
        assertEquals(List.of("minecraft:block.amethyst_cluster.break"), sink.sounds);
    }

    @Test
    void theSnareTuftsStandOutsideTheBlockAndReachFullHeightOnTheThirdTick() {
        Vec3 centre = FEET.add(0.0D, 0.5D, 0.0D);
        List<Vec3> grown = drawn(third(), centre, 2, 8, FxArgs.EMPTY, UnarmedPairCues::snareSprout);
        double top = 0.0D;
        for (Vec3 point : grown) {
            assertTrue(CueKit.flat(point.subtract(FEET)).length() >= 0.54D, point.toString());
            top = Math.max(top, point.y() - FEET.y());
        }
        assertEquals(0.35D * Math.cos(Math.toRadians(15.0D)), top, 0.03D);
    }

    @Test
    void theBankedTrailGrowsWithTheStacksAndTheHitRingStaysSmall() {
        assertTrue(UnarmedPairCues.bankedLength(5) > UnarmedPairCues.bankedLength(1));
        assertTrue(UnarmedPairCues.bankedRing(5) <= 0.28D);
        Vec3 hit = FEET.add(0.0D, 1.0D, 0.0D);
        FxArgs args = FxArgs.builder().integer("stacks", 5).vector("direction", SOUTH).build();
        assertTrue(farthest(drawn(third(), hit, 3, 8, args, UnarmedPairCues::bankedHit), hit) < 0.3D);
        Recorder sink = third();
        drawn(sink, hit, 0, 8, args, UnarmedPairCues::bankedHit);
        assertEquals(List.of("minecraft:entity.player.attack.strong"), sink.sounds);
    }

    @Test
    void theSmokeTonguesReachTheNewCloudOnTheLastTravelTick() {
        Vec3 to = FEET.add(0.0D, 0.6D, 6.0D);
        FxArgs args = FxArgs.builder().vector("to", to).integer("ticks", 8).build();
        double reach = 0.0D;
        for (Vec3 point : drawn(third(), FEET.add(0.0D, 0.4D, 0.0D), 7, 14, args, UnarmedPairCues::smokeClap)) {
            reach = Math.max(reach, point.z() - FEET.z());
        }
        assertEquals(6.0D, reach, 0.6D);
    }

    @Test
    void thePackBiteNicksTheTargetAndShedsItsSkin() {
        Recorder sink = third();
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).build();
        assertFalse(drawn(third(), FEET.add(0.0D, 1.0D, 0.0D), 1, 8, args, UnarmedPairCues::packBite).isEmpty());
        drawn(sink, FEET.add(0.0D, 1.0D, 0.0D), 0, 8, args, UnarmedPairCues::packBite);
        assertEquals(List.of("minecraft:entity.player.attack.strong"), sink.sounds);
    }

    @Test
    void aClappedBowShedsChipsWithoutTheShieldBreak() {
        Recorder bow = third();
        FxArgs args = FxArgs.builder().text("kind", "bow").vector("rest", FEET.add(0.6D, 0.03D, 0.0D)).build();
        assertFalse(drawn(bow, FEET, 2, 9, args, UnarmedPairCues::guardBreak).isEmpty());
        assertFalse(bow.sounds.contains("minecraft:item.shield.break"));
        Recorder shield = third();
        drawn(shield, FEET, 0, 9, FxArgs.builder().text("kind", "shield").build(), UnarmedPairCues::guardBreak);
        assertTrue(shield.sounds.contains("minecraft:item.shield.break"));
    }

    @Test
    void theTurningPalmRippleOpensOutAcrossTheConeAndFades() {
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).number("reach", 6.5D).integer("turned", 3).build();
        Recorder sink = third();
        List<Vec3> early = drawn(sink, FEET, 1, UnarmedBlockingCues.TURN_TICKS, args, UnarmedBlockingCues::turningPalm);
        List<Vec3> late = drawn(third(), FEET, 5, UnarmedBlockingCues.TURN_TICKS, args, UnarmedBlockingCues::turningPalm);
        assertFalse(early.isEmpty());
        assertTrue(farthest(late, FEET.add(0.0D, 1.1D, 0.0D)) > farthest(early, FEET.add(0.0D, 1.1D, 0.0D)));
        drawn(sink, FEET, 0, UnarmedBlockingCues.TURN_TICKS, args, UnarmedBlockingCues::turningPalm);
        assertEquals(List.of("minecraft:item.shield.block", "minecraft:entity.player.attack.knockback"), sink.sounds);
        assertTrue(drawn(third(), FEET, UnarmedBlockingCues.TURN_TICKS, UnarmedBlockingCues.TURN_TICKS, args,
                UnarmedBlockingCues::turningPalm).isEmpty());
    }

    @Test
    void theLoadedPalmsParryLightsOnePipPerStackAndTheFinisherOpensARing() {
        FxArgs one = FxArgs.builder().flag("finish", false).integer("stacks", 1).build();
        FxArgs three = FxArgs.builder().flag("finish", false).integer("stacks", 3).build();
        List<Vec3> single = drawn(third(), FEET, 5, UnarmedBlockingCues.LOAD_TICKS, one, UnarmedBlockingCues::loadedPalms);
        List<Vec3> triple = drawn(third(), FEET, 5, UnarmedBlockingCues.LOAD_TICKS, three, UnarmedBlockingCues::loadedPalms);
        assertTrue(triple.size() > single.size());
        FxArgs finish = FxArgs.builder().flag("finish", true).number("height", 1.8D).build();
        Recorder sink = third();
        List<Vec3> ring = drawn(sink, FEET, 3, UnarmedBlockingCues.RING_TICKS, finish, UnarmedBlockingCues::loadedPalms);
        assertFalse(ring.isEmpty());
        assertTrue(ring.stream().allMatch((Vec3 point) -> Math.abs(point.y() - (FEET.y() + 1.08D)) < 0.05D));
        drawn(sink, FEET, 0, UnarmedBlockingCues.RING_TICKS, finish, UnarmedBlockingCues::loadedPalms);
        assertEquals(List.of("minecraft:entity.iron_golem.attack"), sink.sounds);
    }

    @Test
    void theGuardDownSeamIsNotDrawnInFirstPerson() {
        assertTrue(drawn(firstPerson(), FEET, 5, 60, FxArgs.EMPTY, UnarmedPairCues::guardDown).isEmpty());
        assertFalse(drawn(third(), FEET, 5, 60, FxArgs.EMPTY, UnarmedPairCues::guardDown).isEmpty());
    }

    @Test
    void theStrippingBlowDropsItsBeadsWithoutParticles() {
        Recorder sink = third();
        Vec3 chest = FEET.add(0.0D, 1.2D, -0.3D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).build();
        drawn(sink, chest, 0, 10, args, UnarmedPairCues::stripping);
        assertEquals(0, sink.particles);
        assertEquals(List.of("minecraft:block.enchantment_table.use"), sink.sounds);
        assertTrue(farthest(drawn(third(), chest, 3, 10, args, UnarmedPairCues::stripping), chest) < 0.6D);
    }

    @Test
    void thePowerKillRingStaysSmallAndIsGoneByTickFive() {
        Vec3 chest = FEET.add(0.0D, 1.1D, 0.0D);
        FxArgs args = FxArgs.builder().vector("direction", SOUTH).build();
        List<Vec3> points = drawn(third(), chest, 3, 10, args, UnarmedHitCues::powerKill);
        for (Vec3 point : points) {
            assertTrue(point.subtract(chest).length() < 0.285D || point.y() < FEET.y() + 0.1D, point.toString());
        }
        Recorder sink = third();
        drawn(sink, chest, 0, 10, args, UnarmedHitCues::powerKill);
        assertEquals(List.of("minecraft:entity.player.attack.strong"), sink.sounds);
        for (Vec3 point : drawn(third(), chest, 6, 10, args, UnarmedHitCues::powerKill)) {
            assertTrue(point.y() < FEET.y() + 0.1D, point.toString());
        }
    }

    @Test
    void theSecondWindStaysAtTheFeetInFirstPersonAndDropsTheLevelUp() {
        Recorder sink = firstPerson();
        for (int age = 0; age < 16; age++) {
            for (Vec3 point : drawn(sink, FEET, age, 16, FxArgs.EMPTY, UnarmedCues::secondWind)) {
                assertTrue(point.y() <= FEET.y() + 0.1D, point.toString());
            }
        }
        assertFalse(sink.sounds.contains("minecraft:entity.player.levelup"));
        assertTrue(sink.sounds.contains("minecraft:entity.player.breath"));
    }

    @Test
    void theSnareBlockIsDrawnAsABrambleNotACobweb() throws IOException {
        try (InputStream model = UnarmedCuesTest.class.getResourceAsStream("/assets/adapt/models/block/snare_web.json")) {
            assertNotNull(model);
            String json = new String(model.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"adapt:block/snare_bramble\""), json);
        }
        assertNotNull(UnarmedCuesTest.class.getResource("/assets/adapt/textures/block/snare_bramble.png"));
    }
}
