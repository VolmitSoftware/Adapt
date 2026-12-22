package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryMendGlintTest {
    private static final int MENDER = 42;
    private static final Vec3 FEET = new Vec3(1324.5D, 72.0D, 1858.5D);
    private static final FxArgs WHOLE = FxArgs.builder().integer("from", 800).integer("to", 0).build();

    @Test
    void inFirstPersonTheGlintRunsUpTheToolInTheLowerRightOfTheViewNotBlocksAhead() {
        for (float pitch : new float[]{-30.0F, 0.0F, 15.0F, 60.0F}) {
            for (float yaw : new float[]{-184.0F, 0.0F, 90.0F}) {
                View view = new View(true, camera(yaw, pitch));
                DiscoveryCues.MendTool tool = DiscoveryCues.mendTool(kit(view, 0));

                assertTrue(tool.ownView());
                for (Vec3 point : List.of(tool.grip(), tool.head())) {
                    Vec3 offset = point.subtract(view.camera.position());
                    assertTrue(offset.length() < 1.2D, "the glint stays within arm's reach of the eye");
                    assertTrue(offset.dot(view.camera.right()) > 0.4D, "on the main-hand side of the view");
                    assertTrue(offset.dot(view.camera.up()) < 0.0D, "below the crosshair, where the tool is drawn");
                    assertTrue(offset.dot(view.camera.forward()) > 0.5D, "in front of the eye");
                }
                Vec3 run = tool.head().subtract(tool.grip());
                assertTrue(run.dot(view.camera.up()) > 0.2D, "the glint climbs from the grip toward the head");
            }
        }
    }

    @Test
    void onlookersSeeTheGlintOnTheMendersHandAndAStreakAlongTheTool() {
        View view = new View(false, camera(0.0F, 0.0F));
        DiscoveryCues.MendTool tool = DiscoveryCues.mendTool(kit(view, 0));

        assertFalse(tool.ownView());
        assertTrue(tool.grip().subtract(FEET).length() < 1.0D);
        assertTrue(tool.head().y() > tool.grip().y());
        for (int age = 0; age < 8; age++) {
            DiscoveryCues.mendGlint(kit(view, age));
        }
        assertTrue(view.meshes.stream().anyMatch((String key) -> key.contains("slot=2")), "the streak along the tool");
    }

    @Test
    void thePressLiftsTheMendersOwnHeldItemOnceAtTheStart() {
        View view = new View(true, camera(0.0F, 15.0F));
        for (int age = 0; age < 8; age++) {
            DiscoveryCues.mendGlint(kit(view, age));
        }

        assertEquals(List.of(MENDER), view.raised);
    }

    private static CueKit kit(View view, int age) {
        return new CueKit(view, age, 8, true, FEET, WHOLE, MENDER, Id.adapt("discovery"), new Random(7));
    }

    private static CueKit.Camera camera(float yaw, float pitch) {
        return new CueKit.Camera(new UiCamera(FEET.x(), FEET.y() + 1.62D, FEET.z(), yaw, pitch, 70.0D), 1920, 1080, true);
    }

    private static final class View implements CueKit.Sink {
        private final boolean firstPerson;
        private final CueKit.Camera camera;
        private final List<String> meshes = new ArrayList<>();
        private final List<Integer> raised = new ArrayList<>();

        View(boolean firstPerson, CueKit.Camera camera) {
            this.firstPerson = firstPerson;
            this.camera = camera;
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
            return camera.forward();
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
        public void raiseHeldItem(int entityId) {
            raised.add(entityId);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(String.valueOf(key));
        }
    }
}
