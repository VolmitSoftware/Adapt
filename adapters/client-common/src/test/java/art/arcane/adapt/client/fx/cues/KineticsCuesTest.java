package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Kinetics cues of the effect pass, drawn headless. */
class KineticsCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int GROUND_CELL = 63;
    private static final Id STAR = Shells.texture("star");
    private static final Id STREAK = Shells.texture("streak");
    private static final Id IMPACT = Shells.texture("impact");
    private static final Id GUST = Shells.texture("gust");

    private record Surface(Id texture, List<Vec3> points, int alpha) {
    }

    private record Drawn(Id type, Vec3 at, ParticleSpec spec) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Surface> surfaces = new ArrayList<>();
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final Map<UUID, Vec3> entities = new HashMap<>();
        private Vec3 motion;
        private boolean ownEyes;
        private UUID viewer;
        private CueKit.Camera camera;
        private double bodyYaw = Double.NaN;

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            surfaces.addAll(surfaces(mesh));
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            surfaces.addAll(surfaces(frames.apply(0)));
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec.type(), new Vec3(x, y, z), spec));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
        }

        @Override
        public void loop(Id sound, int entityId, Vec3 at, float volume, float pitch) {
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
            return motion;
        }

        @Override
        public Vec3 look(int entityId) {
            return null;
        }

        @Override
        public Vec3 position(UUID entity) {
            return entities.get(entity);
        }

        @Override
        public boolean self(UUID entity) {
            return entity.equals(viewer);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return ownEyes;
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public double bodyYaw(int entityId) {
            return bodyYaw;
        }
    }

    @BeforeAll
    static void register() {
        SkillCues.registerAll();
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static List<Surface> surfaces(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        List<Surface> found = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            List<Vec3> points = new ArrayList<>();
            for (int at = 0; at < v.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(v[at], v[at + 1], v[at + 2]));
            }
            int alpha = 0;
            for (int color : batch.colors()) {
                alpha = Math.max(alpha, color >>> 24);
            }
            found.add(new Surface(batch.texture(), points, alpha));
        }
        WorldMeshes.clear();
        return found;
    }

    private static CueSet.Coded coded(String name) {
        CueRenderer renderer = CueRuntime.coded().get(Id.adapt("kinetics/" + name));
        assertTrue(renderer instanceof CueSet.Coded, name + " is a coded cue");
        return (CueSet.Coded) renderer;
    }

    /** Draws tick {@code age} of cue {@code name} into a fresh copy of nothing but what {@code sink} already holds. */
    private static Recorder draw(Recorder sink, String name, Vec3 anchor, FxArgs args, int age, boolean attached) {
        CueSet.Coded cue = coded(name);
        cue.drawing().draw(new CueKit(sink, age, cue.ticks(args), attached, anchor, args, 7, Id.adapt("kinetics"), new Random(3)));
        return sink;
    }

    private static Recorder drawAll(Recorder sink, String name, Vec3 anchor, FxArgs args, int ticks, boolean attached) {
        for (int age = 0; age < ticks; age++) {
            draw(sink, name, anchor, args, age, attached);
        }
        return sink;
    }

    private static CueKit.Camera camera(Vec3 at) {
        return new CueKit.Camera(new UiCamera(at.x(), at.y(), at.z(), 0.0F, 30.0F, 70.0D), 1920, 1080, true);
    }

    @Test
    void theCutSitsOnTheStruckFlankAndTurnsWithTheBody() {
        Vec3[] right = KineticsPairCuesB.woundCut(FEET, 0.0D, 90.0D, 1.0D, 1.4D, 0.9D);
        Vec3[] left = KineticsPairCuesB.woundCut(FEET, 0.0D, 90.0D, -1.0D, 1.4D, 0.9D);
        Vec3[] turned = KineticsPairCuesB.woundCut(FEET, 90.0D, 90.0D, 1.0D, 1.4D, 0.9D);

        assertEquals(64.0D + 1.4D * 0.55D, right[2].y(), 1.0E-9D);
        assertEquals(FEET.x() - 0.47D, right[2].x(), 1.0E-9D);
        assertEquals(FEET.x() + 0.47D, left[2].x(), 1.0E-9D);
        assertEquals(FEET.z() - 0.47D, turned[2].z(), 1.0E-9D);
        assertEquals(KineticsPairCuesB.WOUND_LENGTH, right[1].subtract(right[0]).length(), 1.0E-9D);
        assertTrue(right[1].y() < right[0].y(), "the rear end hangs lower");
    }

    @Test
    void theCutReadsItsYawAndSideAndDripsFromItsMiddle() {
        FxArgs args = FxArgs.builder().number("yaw", 90.0D).number("side", -1.0D).number("height", 1.4D)
                .number("width", 0.9D).build();
        Recorder sink = new Recorder();
        sink.bodyYaw = 0.0D;
        draw(sink, "running_wound_cut", FEET, args, 0, true);
        Vec3 middle = KineticsPairCuesB.woundCut(FEET, 0.0D, 90.0D, -1.0D, 1.4D, 0.9D)[2];

        List<Drawn> drips = sink.drawn.stream().filter((Drawn d) -> d.type().path().equals("blood_drop")).toList();
        assertEquals(1, drips.size());
        assertEquals(0.0D, drips.get(0).at().subtract(middle).length(), 1.0E-9D);
        assertEquals(2, sink.surfaces.size(), "cut and glint at the hit");
    }

    @Test
    void theGlintIsGoneByTickFour() {
        FxArgs args = FxArgs.builder().number("yaw", 0.0D).number("side", 1.0D).build();
        Recorder three = draw(new Recorder(), "running_wound_cut", FEET, args, 3, true);
        Recorder four = draw(new Recorder(), "running_wound_cut", FEET, args, 4, true);

        assertEquals(2, three.surfaces.size());
        assertEquals(1, four.surfaces.size());
    }

    @Test
    void aThirdPersonThreadEndsAtTheChest() {
        Vec3 chest = FEET.add(0.0D, 1.0D, 0.0D);
        assertEquals(chest, KineticsPairCuesA.drainEnd(FEET.add(0.0D, 0.9D, 3.0D), chest, null));
    }

    @Test
    void aFirstPersonThreadStopsShortOfTheCameraForAnyOffset() {
        Vec3 eye = FEET.add(0.0D, 1.62D, 0.0D);
        Vec3 chest = FEET.add(0.0D, 1.0D, 0.0D);
        for (int angle = 0; angle < 360; angle += 30) {
            for (double reach = 1.8D; reach <= 4.0D; reach += 0.55D) {
                Vec3 out = CueKit.turn(new Vec3(reach, 0.0D, 0.0D), angle);
                Vec3 wound = FEET.add(out.x(), 0.9D, out.z());
                Vec3 end = KineticsPairCuesA.drainEnd(wound, chest, eye);
                if (end != null) {
                    assertTrue(end.subtract(eye).length() >= KineticsPairCuesA.DRAIN_CLEAR - 1.0E-6D,
                            "end " + end + " for wound " + wound);
                }
            }
        }
        assertNull(KineticsPairCuesA.drainEnd(eye.add(0.0D, -0.5D, 1.0D), chest, eye));
    }

    @Test
    void theDrainerInFirstPersonSeesNoThreadWithTheWoundAtTheCamera() {
        UUID target = UUID.randomUUID();
        Recorder sink = new Recorder();
        sink.entities.put(target, FEET.add(0.0D, 0.7D, 0.6D));
        sink.ownEyes = true;
        sink.camera = camera(FEET.add(0.0D, 1.62D, 0.0D));
        FxArgs args = FxArgs.builder().entity("target", target).number("height", 1.9D).build();
        drawAll(sink, "lance_drain", FEET, args, 8, false);

        assertTrue(sink.surfaces.stream().noneMatch((Surface s) -> s.texture().path().contains("tether")),
                "no thread for a wound inside 1.6 blocks");
        assertFalse(sink.sounds.contains(Id.minecraft("entity.wither.hurt")));
        assertTrue(sink.sounds.contains(Id.minecraft("block.sculk.spread")));
    }

    @Test
    void theSmasherInFirstPersonSeesTheCorkscrewStandAhead() {
        UUID smasher = UUID.randomUUID();
        FxArgs args = FxArgs.builder().vector("direction", Vec3.UP).entity("owner", smasher)
                .vector(FxFrame.CAUSE_LOOK, new Vec3(0.0D, -0.8D, 0.6D)).build();
        Recorder own = new Recorder();
        own.viewer = smasher;
        own.camera = camera(FEET.add(0.0D, 1.62D, 0.0D));
        Recorder other = new Recorder();
        other.viewer = UUID.randomUUID();
        other.camera = own.camera;
        drawAll(own, "brewed_burst", FEET, args, 6, false);
        drawAll(other, "brewed_burst", FEET, args, 6, false);

        assertFalse(own.surfaces.isEmpty());
        assertTrue(own.surfaces.stream().flatMap((Surface s) -> s.points().stream())
                .allMatch((Vec3 point) -> point.z() > FEET.z() + 1.5D), "ahead of the smasher");
        assertTrue(other.surfaces.stream().flatMap((Surface s) -> s.points().stream())
                .allMatch((Vec3 point) -> Math.abs(point.z() - FEET.z()) < 0.4D), "round the feet for everyone else");
    }

    @Test
    void plantingAndReleaseBothDraw() {
        Recorder plant = drawAll(new Recorder(), "planted", FEET, FxArgs.builder().id("sound", Id.minecraft("block.stone.break")).build(), 4, false);
        Recorder release = drawAll(new Recorder(), "planted", FEET, FxArgs.builder().flag("release", true).build(), 4, false);

        assertFalse(plant.surfaces.isEmpty());
        assertFalse(release.surfaces.isEmpty());
        assertTrue(plant.sounds.contains(Id.minecraft("block.stone.break")));
        assertTrue(plant.sounds.contains(Id.minecraft("block.heavy_core.place")));
    }

    @Test
    void theShoveRingLiesFlatOnTheGround() {
        Recorder sink = draw(new Recorder(), "frame_shove", FEET, FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 0.8D)).build(), 2, false);
        List<Surface> rings = sink.surfaces.stream().filter((Surface s) -> s.texture().equals(GUST)).toList();

        assertEquals(1, rings.size());
        for (Vec3 point : rings.get(0).points()) {
            assertEquals(64.0D + CueKit.GROUND_LIFT + 0.08D, point.y(), 0.05D);
        }
    }

    @Test
    void theMeteorTrailsNoFireAndNoAlias() {
        Recorder sink = new Recorder();
        sink.motion = new Vec3(0.0D, -2.5D, 0.0D);
        drawAll(sink, "meteor", FEET, FxArgs.builder().number("cap", 3.0D).build(), 20, true);

        assertTrue(sink.drawn.stream().noneMatch((Drawn d) -> d.type().path().equals("dust")));
        assertFalse(sink.sounds.contains(Id.minecraft("entity.blaze.burn")));
        assertFalse(sink.sounds.contains(Id.adapt("kinetics.wind_loop")));
        assertTrue(sink.sounds.contains(Id.minecraft("item.elytra.flying")));
        assertTrue(sink.surfaces.stream().anyMatch((Surface s) -> s.texture().equals(GUST)));
    }

    @Test
    void theDiverInFirstPersonSeesNoCone() {
        Recorder sink = new Recorder();
        sink.motion = new Vec3(0.0D, -2.5D, 0.0D);
        sink.ownEyes = true;
        drawAll(sink, "meteor", FEET, FxArgs.builder().number("cap", 3.0D).build(), 10, true);

        assertTrue(sink.surfaces.isEmpty());
        assertFalse(sink.drawn.isEmpty(), "streaks still rush past");
    }

    private static List<Vec3> glints(boolean own, Vec3 motion, int age) {
        Recorder sink = new Recorder();
        sink.motion = motion;
        sink.ownEyes = own;
        draw(sink, "hang", FEET, FxArgs.EMPTY, age, true);
        return sink.drawn.stream().filter((Drawn d) -> d.type().path().equals("ore_glint")).map(Drawn::at).toList();
    }

    @Test
    void othersSeeTheHangingHelixWithoutGaps() {
        double fall = 0.85D;
        List<Vec3> now = glints(false, new Vec3(0.0D, -fall, 0.0D), 5);

        assertEquals(8, now.size());
        for (int strand = 0; strand < 2; strand++) {
            List<Vec3> rungs = now.subList(strand * 4, strand * 4 + 4);
            for (int rung = 0; rung < 3; rung++) {
                assertEquals(fall / 4.0D, rungs.get(rung + 1).y() - rungs.get(rung).y(), 1.0E-9D);
            }
            assertEquals(FEET.y() + 0.1D + fall * 0.75D, rungs.get(3).y(), 1.0E-9D);
        }
    }

    @Test
    void theHangKeepsItsThreeStrandsInOwnEyesAndItsSlowGlintsAtRest() {
        assertEquals(12, glints(true, new Vec3(0.0D, -0.85D, 0.0D), 12).size());
        assertEquals(2, glints(false, Vec3.ZERO, 12).size());
        assertTrue(glints(false, Vec3.ZERO, 13).isEmpty());
    }

    @Test
    void theConeTightensAsHeatRises() {
        assertTrue(KineticsMoveCues.coneMouth(1.0D) < KineticsMoveCues.coneMouth(0.2D));
        assertEquals(0.0D, KineticsMoveCues.meteorHeat(0.5D, 3.0D), 1.0E-9D);
        assertEquals(1.0D, KineticsMoveCues.meteorHeat(3.0D, 3.0D), 1.0E-9D);
    }

    @Test
    void theBounceRingOvershootsAndSettlesWithoutSprites() {
        Recorder sink = drawAll(new Recorder(), "bounce", FEET, FxArgs.builder().id("sound", Id.minecraft("block.wool.fall")).number("volume", 0.6D).build(), 10, false);

        assertTrue(sink.surfaces.stream().noneMatch((Surface s) -> s.texture().equals(STAR)));
        assertTrue(KineticsMoveCues.bounceRadius(3) > KineticsMoveCues.BOUNCE_SETTLE);
        assertEquals(KineticsMoveCues.BOUNCE_SETTLE, KineticsMoveCues.bounceRadius(9), 1.0E-9D);
        assertTrue(sink.sounds.contains(Id.minecraft("block.wool.fall")));
        for (Surface surface : sink.surfaces) {
            for (Vec3 point : surface.points()) {
                assertEquals(64.0D + CueKit.GROUND_LIFT, point.y(), 1.0E-4D);
            }
        }
    }

    @Test
    void thePikemanThrustAndFlashAreGoneByTickFour() {
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 0.8D)).number("shaft", 2.0D)
                .number("drop", 0.95D).id("block", Id.minecraft("grass_block")).build();
        Recorder early = draw(new Recorder(), "pikeman_shove", FEET.add(0.0D, 0.95D, 0.0D), args, 1, false);
        Recorder late = draw(new Recorder(), "pikeman_shove", FEET.add(0.0D, 0.95D, 0.0D), args, 4, false);

        assertTrue(early.surfaces.stream().anyMatch((Surface s) -> s.texture().equals(STREAK)));
        assertTrue(early.surfaces.stream().anyMatch((Surface s) -> s.texture().equals(IMPACT)));
        assertTrue(late.surfaces.stream().noneMatch((Surface s) -> s.texture().equals(STREAK) || s.texture().equals(IMPACT)));
        assertTrue(late.surfaces.stream().noneMatch((Surface s) -> s.texture().equals(GUST) || s.texture().equals(MeshArt.RIPPLE)));
    }
}
