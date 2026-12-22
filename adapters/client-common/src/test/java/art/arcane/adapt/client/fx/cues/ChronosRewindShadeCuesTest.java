package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rewind shades and the mark shade for the actor in first person: shown away from the camera, never through it. */
class ChronosRewindShadeCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final double EYE = 1.62D;

    private static final class Viewer implements CueKit.Sink {
        private final Map<Object, WorldMeshes.Mesh> meshes = new HashMap<>();
        private final boolean firstPerson;
        private final CueKit.Camera camera;

        Viewer(boolean firstPerson, Vec3 eye) {
            this.firstPerson = firstPerson;
            camera = new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, firstPerson);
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
            return firstPerson;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.put(key, mesh);
            WorldMeshes.show(key, mesh);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Viewer viewer, int age, int lifetime, FxArgs args) {
        return new CueKit(viewer, age, lifetime, false, FEET, args, 3, Id.adapt("chronos"), new Random(3));
    }

    /** Shade 0 stands 3 blocks to the side, shade 1 on the actor's own feet, shade 2 five blocks dead ahead. */
    private static FxArgs trace() {
        Vec3 pose = new Vec3(0.0D, 0.0D, 0.2D);
        return FxArgs.builder().integer("steps", 3)
                .vector("feet0", FEET.add(3.0D, 0.0D, 0.5D)).vector("pose0", pose)
                .vector("feet1", FEET).vector("pose1", pose)
                .vector("feet2", FEET.add(0.0D, 0.0D, 5.0D)).vector("pose2", pose)
                .build();
    }

    @Test
    void theActorInFirstPersonSeesOnlyTheShadeClearOfTheCameraAndTheCrosshair() {
        Viewer actor = new Viewer(true, FEET.add(0.0D, EYE, 0.0D));
        ChronosAdaptRewindCues.rewindTrace(kit(actor, 6, RewindShade.DURATION, trace()));

        assertEquals(6, actor.meshes.size());
        assertTrue(ChronosRowCuesTest.frame().stream().allMatch((ChronosRowCuesTest.Vertex v) -> v.alpha() > 0
                && v.at().x() > 12.0D));
    }

    @Test
    void onlookersStillSeeEveryShade() {
        Viewer onlooker = new Viewer(false, FEET.add(-6.0D, EYE, -6.0D));
        ChronosAdaptRewindCues.rewindTrace(kit(onlooker, 6, RewindShade.DURATION, trace()));

        assertEquals(18, onlooker.meshes.size());
    }

    @Test
    void ownViewFadesInBetweenTheCameraAndOneAndAHalfBlocks() {
        List<Transform> body = RewindShade.pose(0.0D, 0.0D, 0.0D);
        Vec3 side = FEET.add(3.0D, 0.0D, 0.0D);
        Viewer touching = new Viewer(true, side.add(0.2D, EYE, 0.0D));
        Viewer clear = new Viewer(true, side.add(2.2D, EYE, 0.0D));

        assertEquals(0.0D, ChronosAdaptRewindCues.ownView(kit(touching, 0, 10, FxArgs.EMPTY), side, body));
        assertEquals(1.0D, ChronosAdaptRewindCues.ownView(kit(clear, 0, 10, FxArgs.EMPTY), side, body));
    }

    private static FxArgs mark() {
        return FxArgs.builder().vector("feet", FEET).vector("pose", new Vec3(0.0D, 0.0D, 0.0D)).build();
    }

    @Test
    void theMarkStandsAsAGlassShadeForOnlookers() {
        Viewer onlooker = new Viewer(false, FEET.add(-6.0D, EYE, -6.0D));
        ChronosAdaptRewindCues.rewindMark(kit(onlooker, 20, 10, mark()));

        assertEquals(6, onlooker.meshes.size());
        Set<Integer> markLook = colours();
        WorldMeshes.clear();
        FxArgs one = FxArgs.builder().integer("steps", 1).vector("feet0", FEET).vector("pose0", new Vec3(0.0D, 0.0D, 0.0D))
                .build();
        ChronosAdaptRewindCues.rewindTrace(kit(new Viewer(false, FEET.add(-6.0D, EYE, -6.0D)), 0, RewindShade.DURATION, one));
        assertEquals(colours(), markLook);
    }

    private static Set<Integer> colours() {
        Set<Integer> colours = new HashSet<>();
        for (ChronosRowCuesTest.Vertex vertex : ChronosRowCuesTest.frame()) {
            colours.add(vertex.rgb());
        }
        return colours;
    }

    @Test
    void theMarkerSeesTheirShadeOnlyOnceTheyStandClearOfIt() {
        Viewer standing = new Viewer(true, FEET.add(0.0D, EYE, 0.0D));
        ChronosAdaptRewindCues.rewindMark(kit(standing, 20, 10, mark()));
        assertTrue(standing.meshes.isEmpty());

        Viewer away = new Viewer(true, FEET.add(4.0D, EYE, -1.0D));
        ChronosAdaptRewindCues.rewindMark(kit(away, 20, 10, mark()));
        assertEquals(6, away.meshes.size());
    }

    @Test
    void theMarkerLookingStraightAtTheirMarkSeesIt() {
        Viewer facing = new Viewer(true, FEET.add(0.0D, EYE, -5.0D));
        ChronosAdaptRewindCues.rewindMark(kit(facing, 20, 10, mark()));

        assertEquals(6, facing.meshes.size());
    }

    @Test
    void aMarkWithoutAPoseKeepsItsAfterimagesAlone() {
        Viewer onlooker = new Viewer(false, FEET.add(-6.0D, EYE, -6.0D));
        ChronosAdaptRewindCues.rewindMark(kit(onlooker, 20, 10, FxArgs.EMPTY));

        assertTrue(onlooker.meshes.isEmpty());
    }
}
