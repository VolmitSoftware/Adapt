package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.api.fx.ProgressMagic;
import org.junit.jupiter.api.AfterEach;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.function.IntFunction;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RibbonCuesTest {
    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void skyrunnerFansAcrossAndBehindTheHeelsThenClears() {
        var args = FxArgs.builder().flag("air", true).vector("direction", new Vec3(0, 0, -1)).build();
        for (int tick : new int[]{4, 10}) {
            WorldMeshes.clear();
            AgilityMoveCues.wings(new CueKit(new Recorder(), tick, 11, false, Vec3.ZERO, args,
                    -1, null, new Random(1)), false);
            for (Vec3 eye : List.of(new Vec3(0, 2, -6), new Vec3(6, 2, 0))) {
                var frame = WorldMeshes.frame(eye.x(), eye.y(), eye.z(), .5F);
                if (tick == 10) {
                    assertTrue(frame.isEmpty());
                    continue;
                }
                assertEquals(1, frame.size());
                var batch = frame.getFirst();
                assertEquals(Shells.texture("skyrunner_quill"), batch.texture());
                int stride = WorldMeshes.STRIDE;
                float[] vertices = batch.vertices();
                int vane = 8 * 4 * stride;
                assertEquals(6 * vane, vertices.length);
                // Batches group meshes by texture and can emit the six feathers in any order.
                var across = new DoubleSummaryStatistics();
                var height = new DoubleSummaryStatistics();
                var depth = new DoubleSummaryStatistics();
                for (int tip = vane - 2 * stride; tip < vertices.length; tip += vane) {
                    across.accept(vertices[tip]);
                    height.accept(vertices[tip + 1]);
                    depth.accept(vertices[tip + 2]);
                }
                assertTrue(across.getMin() < -0.9 && across.getMax() > 0.9);
                assertTrue(depth.getMax() - depth.getMin() > 0.36);
                assertTrue(height.getMax() - height.getMin() > 0.24);
            }
        }
    }

    @Test
    void sharedPainReachesOnlyItsRecipientsAndTheSmashTravelsPastTheNova() {
        Vec3 anchor = new Vec3(500, -38, 500);
        UUID nearby = UUID.randomUUID();
        var sink = new Recorder() {
            @Override public Vec3 position(UUID id) {
                return id.equals(nearby) ? anchor.add(3, -1, 0) : null;
            }
        };
        var args = FxArgs.builder().integer("count", 2).entity("t0", nearby).entity("t1", UUID.randomUUID())
                .vector("reach0", new Vec3(7, 0, 0)).build();
        for (int tick = 0; tick < 12; tick++) {
            WorldMeshes.clear();
            var kit = new CueKit(sink, tick, 12, false, anchor, args, -1, null, new Random(1));
            TragOulCues.bloodWave(kit);
            var wave = WorldMeshes.frame(502, -36.38, 504, .5F);
            assertEquals(tick < 10 ? 1 : 0, wave.size());
            if (tick == 5) assertTip(wave.getFirst().vertices(), 3);
            if (tick >= 8) continue;
            WorldMeshes.clear();
            KineticsPairCuesA.boneBlast(kit);
            var blast = WorldMeshes.frame(502, -36.38, 504, .5F);
            assertEquals(tick < 7 ? 1 : 0, blast.size());
            if (tick == 5) assertTip(blast.getFirst().vertices(), 7);
        }
    }

    private static void assertTip(float[] vertices, double expected) {
        double farthest = 0;
        for (int i = 0; i < vertices.length; i += WorldMeshes.STRIDE) {
            farthest = Math.max(farthest, vertices[i]);
            assertTrue(Math.abs(vertices[i + 1]) < 1 && Math.abs(vertices[i + 2]) < 1);
        }
        assertEquals(expected, farthest, .03);
    }

    @Test
    void impactStrokesStayNearTheTargetAndRelease() {
        record Gesture(int life, java.util.function.Consumer<CueKit> draw) {}
        var paths = new HashSet<List<Vec3>>();
        Vec3 anchor = new Vec3(500, -38, 500);
        for (var gesture : List.of(new Gesture(14, KineticsMoveCues::brace), new Gesture(7, KineticsMoveCues::charge),
                new Gesture(8, AgilityPairCuesA::blastRider), new Gesture(12, AgilityPairCuesA::blastRiderLand),
                new Gesture(10, PickaxeDetailCues::moltenCrumb),
                new Gesture(14, DiscoveryTravel::botanist), new Gesture(12, DiscoveryTravel::remedy),
                new Gesture(11, DiscoveryTravel::footfall), new Gesture(12, DiscoveryTravel::overlook),
                new Gesture(13, DiscoveryTravel::bookmark),
                new Gesture(11, KineticsMoveCues::comet), new Gesture(14, KineticsPairCuesB::runeShatter),
                new Gesture(12, BlockingHitCues::snare), new Gesture(12, BlockingHitCues::sandBurst),
                new Gesture(10, BlockingHitCues::wallSlam), new Gesture(16, BlockingHitCues::witherBash))) {
            var path = new ArrayList<Vec3>();
            for (int tick = 0; tick < gesture.life; tick++) {
                WorldMeshes.clear();
                gesture.draw.accept(new CueKit(new Recorder(), tick, gesture.life, false, anchor,
                        FxArgs.builder().vector("direction", Vec3.UP).build(), -1, null, new Random(1)));
                var frame = WorldMeshes.frame(502, -36.38, 504, .5F);
                assertTrue(frame.size() <= 2);
                if (tick < Math.min(8, gesture.life - 1)) assertTrue(!frame.isEmpty());
                if (tick == gesture.life - 1) assertTrue(frame.isEmpty());
                for (var strip : frame) {
                    assertEquals(MeshArt.BAND, strip.texture());
                    float[] vertices = strip.vertices();
                    for (int i = 0; i < vertices.length; i += WorldMeshes.STRIDE) {
                        var point = new Vec3(vertices[i], vertices[i + 1], vertices[i + 2]);
                        assertTrue(point.isFinite() && point.length() < 3, point.toString());
                        path.add(point);
                    }
                }
            }
            assertTrue(paths.add(path));
        }
    }

    @Test
    void eachChronosStopHasItsOwnOpenPathAndExpires() {
        assertEquals(ChronosBind.TOUCH, ChronosBind.read(FxArgs.EMPTY));
        var shapes = new HashSet<List<Vec3>>();
        for (ChronosBind bind : ChronosBind.values()) {
            var args = FxArgs.builder().text("bind", bind.name()).number("width", .9).build();
            assertEquals(bind, ChronosBind.read(FxArgs.decode(args.encode())));
            var path = new ArrayList<Vec3>();
            for (int tick = 0; tick <= 14; tick++) {
                WorldMeshes.clear();
                ChronosCues.root(new CueKit(new Recorder(), tick, 14, false, Vec3.ZERO, args, -1, null, new Random(1)));
                var frame = WorldMeshes.frame(2, 1.62, 4, .5F);
                int last = bind.ticks() + (bind == ChronosBind.ECHO ? 5 : 3);
                assertEquals(tick >= last, frame.isEmpty(), bind.name() + " tick " + tick);
                Vec3 point = bind.point(new Vec3(0, 0, 1), .9, tick);
                assertTrue(point.isFinite() && point.length() < 2.5);
                path.add(point);
            }
            assertTrue(path.getFirst().subtract(path.getLast()).length() > .2);
            assertTrue(shapes.add(path));
        }
    }

    @Test
    void stillnessUsesSmallOpenStrokesWithDistinctMotion() {
        record Gesture(int life, java.util.function.Consumer<CueKit> draw) {}
        var shapes = new HashSet<List<Vec3>>();
        for (var gesture : List.of(new Gesture(15, Stillness::settle), new Gesture(9, Stillness::guard),
                new Gesture(7, Stillness::hours), new Gesture(7, Stillness::water), new Gesture(13, Stillness::craft),
                new Gesture(12, Stillness::room), new Gesture(12, Stillness::sprout), new Gesture(10, Stillness::pack))) {
            var shape = new ArrayList<Vec3>();
            for (int tick : new int[]{1, 3, 5}) {
                WorldMeshes.clear();
                gesture.draw.accept(new CueKit(new Recorder(), tick, gesture.life, false, Vec3.ZERO,
                        FxArgs.builder().number("dx", 1.2).build(), -1, null, new Random(1)));
                var frame = WorldMeshes.frame(2, 1.62, 4, .5F);
                assertEquals(1, frame.size());
                assertEquals(MeshArt.BAND, frame.getFirst().texture());
                float[] vertices = frame.getFirst().vertices();
                assertTrue(vertices.length > 0 && vertices.length <= 24 * WorldMeshes.STRIDE);
                for (int i = 0; i < vertices.length; i += WorldMeshes.STRIDE) {
                    var point = new Vec3(vertices[i], vertices[i + 1], vertices[i + 2]);
                    assertTrue(point.isFinite());
                    shape.add(point);
                }
            }
            assertTrue(shapes.add(shape));
        }
    }

    @Test
    void cindersMoveIndependentlyAndStopAtTheEndOfTheCue() {
        var shapes = new HashSet<List<Vec3>>();
        for (CinderMarks mark : CinderMarks.values()) {
            List<Vec3> path = new ArrayList<>();
            for (int tick = 0; tick <= 10; tick++) {
                double t = tick / 10.0;
                WorldMeshes.clear();
                var kit = new CueKit(new Recorder(), tick, 10, false, Vec3.ZERO, FxArgs.EMPTY, -1, null, new Random(1));
                mark.draw(kit, 0, Vec3.ZERO, Vec3.UP, t, 0xFFFFFF);
                var frame = WorldMeshes.frame(2, 1.62, 4, .5F);
                assertEquals(tick == 10, frame.isEmpty(), mark.name());
                for (int i = 0; i <= 16; i++) {
                    Vec3 point = mark.path(i / 16.0, t);
                    assertTrue(Double.isFinite(point.length()));
                    path.add(point);
                }
            }
            assertTrue(shapes.add(path), mark.name());
        }
    }

    @Test
    void wakesRemainOpenAndDistinctEvenOnVerticalDives() {
        var silhouettes = new HashSet<List<Vec3>>();
        for (SeaFoam gesture : SeaFoam.values()) {
            List<Vec3> path = new ArrayList<>();
            for (int tick = 0; tick < 10; tick++) {
                double time = tick / 10.0;
                assertTrue(gesture.point(0, time).distance(gesture.point(1, time)) > .01, gesture.name());
                for (int i = 0; i <= 14; i++) {
                    path.add(gesture.point(i / 14.0, time));
                }
                for (Vec3 axis : List.of(Vec3.ZERO, Vec3.UP, new Vec3(0, -1, 0))) {
                    WorldMeshes.clear();
                    var kit = new CueKit(new Recorder(), tick, 10, false, Vec3.ZERO, FxArgs.EMPTY, -1, null, new Random(1));
                    gesture.draw(kit, 0, Vec3.ZERO, axis, time, 0xFFFFFF);
                    var frame = WorldMeshes.frame(2, 1.62, 4, .5F);
                    assertTrue(frame.stream().anyMatch(batch -> batch.vertices().length > 0), gesture.name());
                    for (var batch : frame) {
                        for (float value : batch.vertices()) {
                            assertTrue(Float.isFinite(value), gesture.name());
                        }
                    }
                }
            }
            assertTrue(silhouettes.add(path), gesture.name());
        }
    }

    @Test
    void kineticStrokesHaveDifferentSilhouettesFromTakeoffThroughLanding() {
        var silhouettes = new HashSet<List<Vec3>>();
        for (KineticStrokes stroke : KineticStrokes.values()) {
            List<Vec3> shape = new ArrayList<>();
            int ticks = stroke.life + (stroke.strands - 1) * stroke.stagger;
            for (int tick = 0; tick < ticks; tick++) {
                WorldMeshes.clear();
                var kit = new CueKit(new Recorder(), tick, ticks, false, Vec3.ZERO, FxArgs.EMPTY, -1, null, new Random(1));
                stroke.draw(kit, Vec3.ZERO, Vec3.UP, 1, 0xFFFFFF, 0);
                var frame = WorldMeshes.frame(2, 1.62, 4, .5F);
                assertTrue(frame.stream().anyMatch(batch -> batch.vertices().length > 0), stroke.name());
                for (var batch : frame) {
                    for (float value : batch.vertices()) {
                        assertTrue(Float.isFinite(value), stroke.name());
                    }
                }
            }
            for (double phase : new double[]{.2, .5, .85}) {
                for (int n = 0; n < stroke.strands; n++) {
                    for (int i = 0; i <= 12; i++) {
                        shape.add(stroke.point(n, i / 12.0, phase));
                    }
                }
            }
            assertTrue(silhouettes.add(shape), stroke.name());
            WorldMeshes.clear();
            stroke.draw(new CueKit(new Recorder(), ticks, ticks, false, Vec3.ZERO, FxArgs.EMPTY, -1,
                    null, new Random(1)), Vec3.ZERO, 1, 0xFFFFFF);
            assertTrue(WorldMeshes.frame(2, 1.62, 4, 1).isEmpty(), stroke.name());
        }
        assertEquals(KineticStrokes.values().length, silhouettes.size());
    }

    @Test
    void riftFoldsChangeSilhouetteAndReleaseTheirMeshes() {
        var silhouettes = new HashSet<List<Vec3>>();
        for (RiftFolds fold : RiftFolds.values()) {
            List<Vec3> shape = new ArrayList<>();
            for (double phase : new double[]{0.2, 0.5, 0.85}) {
                for (int i = 0; i <= 12; i++) {
                    Vec3 p = fold.fold(i / 12.0, phase);
                    assertTrue(p.isFinite() && p.length() < 3.0, fold.name());
                    shape.add(p);
                }
            }
            assertTrue(silhouettes.add(shape), fold.name());
            fold.play(new CueKit(new Recorder(), 0, 1, false, Vec3.ZERO, FxArgs.EMPTY, -1, null,
                    new Random(1)), Vec3.ZERO, 1.0);
            for (int tick = 0; tick < fold.ticks; tick++) {
                var frame = WorldMeshes.frame(2, 1.62, 4, 0.5F);
                assertTrue(frame.stream().anyMatch(b -> b.vertices().length > 0), fold.name());
                for (var batch : frame) {
                    for (float value : batch.vertices()) {
                        assertTrue(Float.isFinite(value), fold.name());
                    }
                }
                WorldMeshes.tick();
            }
            assertTrue(WorldMeshes.frame(2, 1.62, 4, 1).isEmpty(), fold.name());
        }
        assertEquals(26, silhouettes.size());
    }

    @Test
    void everyProgressionCueDrawsTrailsAndStarsFromMultipleAnglesThenClears() {
        for (ProgressMagic magic : ProgressMagic.values()) {
            boolean trail = false;
            boolean star = false;
            for (int tick = 0; tick < magic.ticks(); tick++) {
                ProgressCues.draw(new CueKit(new Recorder(), tick, magic.ticks(), false, Vec3.ZERO, FxArgs.EMPTY, -1,
                        null, new Random(1)), magic);
                WorldMeshes.tick();
                for (Vec3 eye : new Vec3[]{new Vec3(0, 1.62, 0), new Vec3(0, 2, 6), new Vec3(6, 3, 0)}) {
                    for (var batch : WorldMeshes.frame(eye.x(), eye.y(), eye.z(), 0.5F)) {
                        trail |= batch.texture().path().endsWith("/line.png");
                        star |= batch.texture().path().endsWith("/star.png");
                        for (float value : batch.vertices()) {
                            assertTrue(Float.isFinite(value));
                        }
                    }
                }
            }
            assertTrue(trail && star, magic.name());
            WorldMeshes.tick();
            assertEquals(0, WorldMeshes.frame(0, 2, 6, 1).size());
        }
    }

    @Test
    void openStrokesStayFiniteViewedAlongOrAcrossTheirAxis() {
        for (BrushPath path : BrushPath.values()) {
            for (Vec3 axis : new Vec3[]{Vec3.ZERO, Vec3.UP, new Vec3(-1, 0.1, 0.5)}) {
                for (int tick = 0; tick <= 10; tick++) {
                    WorldMeshes.show(path, MeshArt.stroke(path, MeshArt.BAND, Vec3.ZERO, axis, 1.0, 0.08, tick / 10.0));
                    WorldMeshes.tick();
                    for (Vec3 eye : new Vec3[]{axis.multiply(4), new Vec3(0, 1.62, 0), new Vec3(4, 0, 0)}) {
                        var batches = WorldMeshes.frame(eye.x(), eye.y(), eye.z(), 0.5F);
                        assertTrue(batches.stream().anyMatch(batch -> batch.vertices().length > 0), path.name());
                        for (var batch : batches) {
                            for (float value : batch.vertices()) {
                                assertTrue(Float.isFinite(value), path.name());
                            }
                        }
                    }
                }
                WorldMeshes.clear();
            }
        }
    }

    @Test
    void thePactDrawsOnlyThreadsAndLeavesNoSurfaceBehind() {
        for (int count : new int[]{2, 3}) {
            for (int tick = 0; tick < 14; tick++) {
                TragOulCues.pactThreads(new CueKit(new Recorder(), tick, 14, false, Vec3.ZERO, FxArgs.EMPTY, -1,
                        null, new Random(1)), Vec3.ZERO, count);
                WorldMeshes.tick();
                var frame = WorldMeshes.frame(0, 2, 6, 0.5F);
                if (tick == 6) {
                    assertTrue(frame.stream().anyMatch(batch -> batch.vertices().length > 0));
                }
                for (var batch : frame) {
                    assertEquals(MeshArt.BAND, batch.texture());
                    for (float value : batch.vertices()) {
                        assertTrue(Float.isFinite(value));
                    }
                }
            }
            WorldMeshes.tick();
            assertTrue(WorldMeshes.frame(0, 2, 6, 1).isEmpty());
        }
    }

    @Test
    void mutationMotionIsDistinctWithoutColourAndClearsAfterTheLastFrame() {
        record Scene(int ticks, CueSet.Drawing drawing) {}
        var differences = new HashSet<List<List<Integer>>>();
        for (Scene scene : List.of(
                new Scene(20, RiftChargeCues::gateCharge),
                new Scene(12, CraftingCues::masterworkRoll),
                new Scene(14, CraftingCues::netMaker),
                new Scene(12, CraftingCues::riftRipple),
                new Scene(12, CraftingCues::gustBurst),
                new Scene(24, CraftingCues::clockRing),
                new Scene(12, DiscoveryCues::appraise),
                new Scene(14, DiscoveryCues::groundRipple),
                new Scene(10, DiscoveryCues::inkSplash),
                new Scene(12, DiscoveryCues::pageFlutter),
                new Scene(12, DiscoveryCues::lorekeeper),
                new Scene(14, DiscoveryCues::xpShield),
                new Scene(16, DiscoveryCues::xpClutch),
                new Scene(16, DiscoveryCues::unityMilestone),
                new Scene(10, ExcavationDigCues::enchantClod),
                new Scene(12, EnchantedInk::reroll),
                new Scene(24, EnchantedInk::flourish),
                new Scene(14, EnchantedInk::ruin),
                new Scene(10, EnchantedInk::salvage),
                new Scene(16, EnchantedInk::reforge),
                new Scene(12, EnchantedInk::awaken),
                new Scene(10, EnchantedInk::hex),
                new Scene(12, EnchantedInk::ripen),
                new Scene(12, EnchantedInk::rift),
                new Scene(10, EnchantedInk::draw),
                new Scene(14, EnchantedInk::inscribe),
                new Scene(12, EnchantedInk::lift),
                new Scene(12, EnchantedInk::bind),
                new Scene(10, EnchantedInk::soak),
                new Scene(8, EnchantedInk::stamp),
                new Scene(8, EnchantedInk::down),
                new Scene(8, EnchantedInk::cushion),
                new Scene(8, EnchantedInk::scuff),
                new Scene(12, HerbalismTendrils::spring),
                new Scene(8, HerbalismTendrils::brace),
                new Scene(8, HerbalismTendrils::thorn),
                new Scene(10, HerbalismTendrils::snare),
                new Scene(12, HerbalismTendrils::steam),
                new Scene(28, HerbalismTendrils::seep),
                new Scene(8, BrewDrops::pet),
                new Scene(10, BrewDrops::golem),
                new Scene(7, BrewDrops::grip),
                new Scene(11, BrewDrops::scent),
                new Scene(9, BrewDrops::vintage),
                new Scene(10, BrewDrops::hobble),
                new Scene(14, BrewDrops::seep),
                new Scene(13, BrewDrops::cleanse),
                new Scene(12, BrewDrops::shelf),
                new Scene(13, BrewDrops::nausea),
                new Scene(9, BrewDrops::fatigue),
                new Scene(22, BrewDrops::echo),
                new Scene(1, ChronosPairCues::borrowedAirtime),
                new Scene(1, ChronosPairCues::lastSecondParry),
                new Scene(1, ChronosPairHoldCues::pearlStasis),
                new Scene(2, ChronosPairHoldCues::heldFireballs),
                new Scene(1, ChronosUndoPairCues::mendedMoment),
                new Scene(12, AgilityPairCuesA::diveRoll),
                new Scene(1, AgilityPairCuesA::gapVault),
                new Scene(11, AgilityPairCuesB::wallStasis),
                new Scene(10, AgilityPairCuesB::stasisClock),
                new Scene(14, AgilityPairCuesB::pickGroove),
                new Scene(9, AgilityPairCuesB::skippingStone))) {
            List<List<Integer>> motion = new ArrayList<>();
            FxArgs args = FxArgs.builder().number("dx", 1).number("dz", 0.2).build();
            for (int tick = 0; tick < 30; tick++) {
                if (tick < scene.ticks()) {
                    scene.drawing().draw(new CueKit(new Recorder(), tick, scene.ticks(), false, Vec3.ZERO, args,
                            -1, null, new Random(3)));
                }
                WorldMeshes.tick();
                List<Integer> geometry = new ArrayList<>();
                for (var batch : WorldMeshes.frame(1, 2, 5, 0.5F)) {
                    for (float value : batch.vertices()) {
                        assertTrue(Float.isFinite(value));
                        geometry.add(Math.round(value * 1000));
                    }
                }
                if (!geometry.isEmpty()) {
                    motion.add(geometry);
                }
            }
            assertTrue(new HashSet<>(motion).size() > 2);
            assertTrue(differences.add(motion), "A different tint alone cannot distinguish these gestures");
            assertTrue(WorldMeshes.frame(1, 2, 5, 1).isEmpty());
        }
    }

    private static class Recorder implements CueKit.Sink {
        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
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
    }
}
