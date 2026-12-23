package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchitectCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.5D, 10.5D);
    private static final Id ARCHITECT = Id.adapt("architect");
    private static final Id LINE = Id.adapt("textures/fx/line.png");
    private static final Id RIFT_TEAR = Id.adapt("textures/fx/rift_tear.png");
    private static int nextEntity = 1000;

    /** Records what a cue drew: mesh calls, particles and sounds. */
    private static final class Recorder implements CueKit.Sink {
        private final List<Object> meshes = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private CueKit.Camera camera;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(key);
            WorldMeshes.show(key, mesh);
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
            return new Vec3(0.0D, 0.0D, 1.0D);
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return camera != null && camera.firstPerson();
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.Mesh first = frames.apply(0);
            if (first != null) {
                WorldMeshes.show(key, first);
            }
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, int entity, FxArgs args) {
        WorldMeshes.clear();
        Recorder recorder = new Recorder();
        cue.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, entity, ARCHITECT, new Random(age)));
        return recorder;
    }

    private static List<WorldMeshes.Batch> batches() {
        return WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F);
    }

    private static List<Vec3> vertices(Id texture) {
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : batches()) {
            if (texture != null && !batch.texture().equals(texture)) {
                continue;
            }
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
        }
        return points;
    }

    private static FxArgs stains(int count) {
        FxArgs.Builder args = FxArgs.builder().integer("ticks", 400);
        for (int i = 0; i < count; i++) {
            args.vector("p" + i, ANCHOR.add(i, 0.52D, 0.0D)).number("r" + i, 0.46D).color("c" + i, Rgb.of(0x33EBFF))
                    .integer("e" + i, 400);
        }
        return args.build();
    }

    @Test
    void tinctureStainLaysOneTintedDiscPerStain() {
        int entity = nextEntity++;
        Recorder drawn = draw(ArchitectStateCues::tinctureStain, 0, 400, entity, stains(3));

        assertEquals(3, drawn.meshes.size());
        for (WorldMeshes.Batch batch : batches()) {
            for (int color : batch.colors()) {
                assertEquals(0x33EBFF, color & 0xFFFFFF);
            }
        }
    }

    @Test
    void aStainDroppedFromTheArgsFadesWithinSixTicks() {
        int entity = nextEntity++;
        for (int age = 0; age < 4; age++) {
            draw(ArchitectStateCues::tinctureStain, age, 400, entity, stains(2));
        }
        Recorder fading = draw(ArchitectStateCues::tinctureStain, 4, 400, entity, stains(1));
        assertEquals(2, fading.meshes.size());
        Recorder gone = null;
        for (int age = 5; age <= 10; age++) {
            gone = draw(ArchitectStateCues::tinctureStain, age, 400, entity, stains(1));
        }

        assertEquals(1, gone.meshes.size());
    }

    @Test
    void aStainIsAlmostGoneOneTickBeforeItRunsDry() {
        assertTrue(ArchitectStateCues.stainAlpha(200, 1, 400) < 0.05D);
        assertTrue(ArchitectStateCues.stainAlpha(200, 200, 400) > 0.15D);
    }

    @Test
    void strapsLieOnlyOnMaskedFacesAsFlatLineCardsIncludingTheTop() {
        int entity = nextEntity++;
        Recorder top = draw(ArchitectStateCues::strapFade, 0, 400, entity, FxArgs.builder().integer("faces", 1).build());
        assertEquals(6, top.meshes.size());
        for (Vec3 point : vertices(null)) {
            assertTrue(point.y() > ANCHOR.y() + 0.5D, "a top strap stays on the top face");
        }

        Recorder two = draw(ArchitectStateCues::strapFade, 0, 400, nextEntity++, FxArgs.builder().integer("faces", 1 | 4).build());
        assertEquals(12, two.meshes.size());
        for (WorldMeshes.Batch batch : batches()) {
            assertEquals(LINE, batch.texture());
        }
    }

    @Test
    void theBraceFlickPlaysTheHitForTheNearestThreeOnly() {
        FxArgs.Builder args = FxArgs.builder().integer("ticks", 20);
        for (int i = 0; i < 5; i++) {
            args.vector("b" + i, ANCHOR.add(i + 1, 0.0D, 0.0D)).integer("f" + i, 63).integer("d" + i, 0);
        }
        Recorder drawn = draw(ArchitectStateCues::braceSet, 0, 20, nextEntity++, args.build());

        long hits = drawn.sounds.stream().filter((Id sound) -> sound.path().equals("block.stone.hit")).count();
        assertEquals(3, hits);
        assertEquals(1, drawn.sounds.stream().filter((Id sound) -> sound.path().equals("block.chain.place")).count());
    }

    @Test
    void theWardSeamCoolsFromEmberToCrustByTickTwelve() {
        draw(ArchitectStateCues::wardSet, 12, 14, nextEntity++, FxArgs.builder().integer("faces", 1).build());

        for (WorldMeshes.Batch batch : batches()) {
            for (int color : batch.colors()) {
                assertEquals(SkillMaterial.NETHER_CRUST.packed() & 0xFFFFFF, color & 0xFFFFFF);
            }
        }
        draw(ArchitectStateCues::wardOverlay, 20, 400, nextEntity++, FxArgs.builder().integer("faces", 2).build());
        for (Vec3 point : vertices(null)) {
            assertTrue(point.y() < ANCHOR.y() - 0.5D, "the bottom seam stays on the bottom face");
        }
    }

    @Test
    void theScaffoldPocketHangsUnderThePlateAndShrinksWithItsLife() {
        draw(ArchitectStateCues::scaffoldPocket, 20, 1, nextEntity++, FxArgs.builder().integer("ticks", 2400).build());
        List<Vec3> points = vertices(null);
        assertFalse(points.isEmpty());
        for (Vec3 point : points) {
            assertTrue(point.y() <= ANCHOR.y() + 0.36D + 1.0E-4D, "nothing rises over the plate");
        }
        assertTrue(ArchitectStateCues.pocketRadiusScale(0.1D) < ArchitectStateCues.pocketRadiusScale(1.0D));
        assertTrue(ArchitectStateCues.pocketDepthScale(0.1D) < ArchitectStateCues.pocketDepthScale(1.0D));
    }

    @Test
    void theRefillBubblesStopShortOfTheSwimmer() {
        Vec3 to = ANCHOR.add(0.0D, -2.0D, 3.0D);
        draw(ArchitectStateCues::bubblePocket, 11, 12, nextEntity++, FxArgs.builder().vector("to", to).number("life", 1.0D).build());

        List<Vec3> points = vertices(Id.adapt("textures/fx/foam.png"));
        double nearest = Double.MAX_VALUE;
        for (Vec3 point : points) {
            nearest = Math.min(nearest, point.distance(to));
        }
        assertTrue(nearest > 0.6D, "no bubble reaches the swimmer's chest");
    }

    @Test
    void theElevatorTearOpensOnDepartureAndOnlyClosesOnArrival() {
        assertTrue(ArchitectPairCues.tearOpen(0, false) < ArchitectPairCues.tearOpen(2, false));
        assertEquals(1.0D, ArchitectPairCues.tearOpen(2, false), 1.0E-9D);
        assertTrue(ArchitectPairCues.tearOpen(0, true) > 0.8D);
        assertTrue(ArchitectPairCues.tearOpen(4, true) < ArchitectPairCues.tearOpen(0, true));
        assertEquals(0.0D, ArchitectPairCues.tearOpen(8, true), 1.0E-9D);
    }

    @Test
    void theFirstPersonPocketTearStaysOutOfTheCentreThird() {
        Vec3 eye = ANCHOR.add(0.0D, 1.62D, 0.0D);
        for (int age = 0; age < 10; age++) {
            WorldMeshes.clear();
            Recorder recorder = new Recorder();
            recorder.camera = new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 0.0F, 70.0D), 1600, 900, true);
            CueKit kit = new CueKit(recorder, age, 10, true, ANCHOR, FxArgs.EMPTY, nextEntity++, ARCHITECT, new Random(age));
            ArchitectPairCues.pocketTopup(kit);
            List<Vec3> tear = vertices(null);
            assertFalse(tear.isEmpty() && age < 9, "tick " + age + " draws the tear");
            for (Vec3 point : tear) {
                assertFalse(kit.inCentreThird(point), "tick " + age + " tear point " + point);
            }
        }
    }

    @Test
    void theRiftSeamLiesOnTheSupportFacePlaneOutsideTheBlock() {
        draw(ArchitectPairCues::riftPlace, 2, 10, nextEntity++, FxArgs.builder().vector("face", Vec3.UP).build());
        List<Vec3> floor = vertices(RIFT_TEAR);
        assertFalse(floor.isEmpty());
        for (Vec3 point : floor) {
            assertEquals(ANCHOR.y() - 0.49D, point.y(), 0.01D);
            assertTrue(Math.max(Math.abs(point.x() - ANCHOR.x()), Math.abs(point.z() - ANCHOR.z())) >= 0.5D - 1.0E-6D);
        }

        draw(ArchitectPairCues::riftPlace, 2, 10, nextEntity++, FxArgs.builder().vector("face", new Vec3(1.0D, 0.0D, 0.0D)).build());
        for (Vec3 point : vertices(RIFT_TEAR)) {
            assertEquals(ANCHOR.x() - 0.49D, point.x(), 0.01D);
        }
    }

    @Test
    void aCounterVolleyLoadCirclesOneBrickPerLoadedHit() {
        Recorder three = draw(ArchitectBlockingCues::counterVolley, 4, 6, nextEntity++, FxArgs.builder()
                .id("block", Id.minecraft("stone")).integer("count", 3).build());
        assertEquals(3, three.meshes.size());

        Recorder thrown = draw(ArchitectBlockingCues::counterVolley, 0, 6, nextEntity++, FxArgs.builder()
                .id("block", Id.minecraft("stone")).integer("count", 3).flag("fire", true).build());
        assertTrue(thrown.meshes.isEmpty());
    }

    @Test
    void eachPackAnimalCallsWithItsOwnVoice() {
        assertEquals(Id.minecraft("entity.llama.ambient"), ArchitectHitCues.hodVoice(Id.minecraft("trader_llama")));
        assertEquals(Id.minecraft("entity.mule.ambient"), ArchitectHitCues.hodVoice(Id.minecraft("mule")));
        assertEquals(Id.minecraft("entity.donkey.ambient"), ArchitectHitCues.hodVoice(Id.minecraft("donkey")));
    }

    @Test
    void theBellJarRisesAsTintedGlassWithOneChimeAndBreaksIntoFlecks() {
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x5A6C81)).number("radius", 4.0D).integer("height", 3).build();
        Recorder rising = draw(ArchitectBrewingCues::bellJar, 0, ArchitectBrewingCues.JAR_TICKS, nextEntity++, args);
        assertFalse(rising.meshes.isEmpty());
        assertEquals(List.of(Id.minecraft("block.amethyst_block.chime")), rising.sounds);
        assertTrue(draw(ArchitectBrewingCues::bellJar, 3, ArchitectBrewingCues.JAR_TICKS, nextEntity++, args).sounds.isEmpty());

        FxArgs fold = FxArgs.builder(args).flag("fold", true).build();
        Recorder folding = draw(ArchitectBrewingCues::bellJar, 0, ArchitectBrewingCues.JAR_TICKS, nextEntity++, fold);
        assertFalse(folding.particles.isEmpty());
        assertEquals(List.of(Id.minecraft("block.glass.break")), folding.sounds);
    }

    @Test
    void theDistilleryRowBubblesEachStandInTurn() {
        FxArgs.Builder builder = FxArgs.builder().integer("count", 3);
        for (int i = 0; i < 3; i++) {
            builder.vector("s" + i, ANCHOR.add(i * 2.0D, 0.0D, 0.0D));
        }
        FxArgs args = builder.build();
        int step = ArchitectBrewingCues.ROW_STEP;
        assertEquals(1, draw(ArchitectBrewingCues::distilleryRow, 0, ArchitectBrewingCues.ROW_TICKS, nextEntity++, args).sounds.size());
        assertEquals(1, draw(ArchitectBrewingCues::distilleryRow, step * 2, ArchitectBrewingCues.ROW_TICKS, nextEntity++, args).sounds.size());
        assertTrue(draw(ArchitectBrewingCues::distilleryRow, step * 2 + 1, ArchitectBrewingCues.ROW_TICKS, nextEntity++, args).sounds.isEmpty());
        assertFalse(draw(ArchitectBrewingCues::distilleryRow, step * 2 + 2, ArchitectBrewingCues.ROW_TICKS, nextEntity++, args).meshes.isEmpty());

        Recorder done = draw(ArchitectBrewingCues::distilleryRow, 0, ArchitectBrewingCues.ROW_TICKS, nextEntity++,
                FxArgs.builder().flag("done", true).build());
        assertFalse(done.meshes.isEmpty());
        assertEquals(List.of(Id.minecraft("block.amethyst_block.chime")), done.sounds);
    }

    @Test
    void theWallSlamCracksTheStruckFaceAndFramesOnlyAnOwnedBlock() {
        FxArgs wall = FxArgs.builder().vector("at", new Vec3(11.0D, 64.7D, 10.3D)).vector("normal", new Vec3(-1.0D, 0.0D, 0.0D))
                .id("block", Id.minecraft("stone")).flag("heavy", true).build();
        draw(ArchitectHitCues::wallSlam, 3, 14, nextEntity++, wall);
        List<Vec3> cracks = vertices(Shells.texture("fracture"));

        assertFalse(cracks.isEmpty());
        for (Vec3 point : cracks) {
            assertEquals(10.97D, point.x(), 1.0E-3D);
        }
        assertTrue(vertices(Shells.texture("blueprint")).isEmpty());

        draw(ArchitectHitCues::wallSlam, 3, 14, nextEntity++, FxArgs.builder(wall).flag("owned", true).build());
        List<Vec3> frame = vertices(Shells.texture("blueprint"));
        Vec3 face = new Vec3(10.98D, 64.5D, 10.5D);

        assertFalse(frame.isEmpty());
        for (Vec3 point : frame) {
            assertEquals(face.x(), point.x(), 1.0E-3D);
            assertTrue(point.distance(face) < 0.7D, "the frame stays on the struck block");
        }
    }

    @Test
    void theWallSlamBreaksTheBlockOnce() {
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("oak_planks")).id("sound", Id.minecraft("block.wood.break")).build();
        List<Id> heard = new ArrayList<>();
        int crumbs = 0;
        for (int age = 0; age < 14; age++) {
            Recorder drawn = draw(ArchitectHitCues::wallSlam, age, 14, nextEntity++, args);
            heard.addAll(drawn.sounds);
            crumbs += drawn.particles.size();
        }

        assertEquals(List.of(Id.minecraft("block.wood.break")), heard);
        assertEquals(12, crumbs);
    }

    @Test
    void sketchedEdgesAreThickerThanTheSalvageOutline() {
        FxArgs args = FxArgs.builder().vector("size", new Vec3(5.0D, 4.0D, 5.0D)).build();

        draw(ArchitectDiscoveryCues::fieldSketches, 20, ArchitectDiscoveryCues.SKETCH_TICKS, -1, args);
        assertEquals(0.1D, barHeight(ANCHOR.add(0.0D, 4.0D, 0.0D)), 1.0E-3D);
        int strongest = 0;
        for (WorldMeshes.Batch batch : batches()) {
            for (int color : batch.colors()) {
                strongest = Math.max(strongest, color >>> 24);
            }
        }
        assertEquals(0.85D * 255.0D, strongest, 1.0D);

        draw(ArchitectDiscoveryCues::salvageRights, 10, ArchitectDiscoveryCues.SALVAGE_TICKS, -1, args);
        assertEquals(0.04D, barHeight(ANCHOR), 1.0E-3D);
    }

    /** Height of the end face of the bar along x that starts at {@code corner}. */
    private static double barHeight(Vec3 corner) {
        double low = Double.MAX_VALUE;
        double high = -Double.MAX_VALUE;
        for (Vec3 point : vertices(null)) {
            if (Math.abs(point.x() - corner.x()) < 1.0E-3D && Math.abs(point.y() - corner.y()) < 0.06D
                    && Math.abs(Math.abs(point.z() - corner.z()) - Math.abs(point.y() - corner.y())) < 1.0E-3D) {
                low = Math.min(low, point.y());
                high = Math.max(high, point.y());
            }
        }
        return high - low;
    }
}
