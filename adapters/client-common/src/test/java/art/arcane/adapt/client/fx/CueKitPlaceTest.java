package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where a cue draws: contact, ground, hands, the camera and the world queries a renderer may ask. */
class CueKitPlaceTest {
    private static final double EPS = 1.0E-9D;
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    /** A sink over a small fake world: block collision tops, fluids, one local player and a camera. */
    private static class World implements CueKit.Sink {
        private final Map<String, Double> tops = new HashMap<>();
        private final Map<String, CueKit.Fluid> fluids = new HashMap<>();
        private Vec3 look;
        private CueKit.Camera camera;
        private boolean rightHanded = true;
        private double bodyYaw = Double.NaN;
        private Id vehicle;
        private CueKit.Blade blade;
        private UUID bladeOf;

        void solid(int x, int y, int z, double top) {
            tops.put(x + "," + y + "," + z, top);
        }

        void fluid(int x, int y, int z, Id type, double height) {
            fluids.put(x + "," + y + "," + z, new CueKit.Fluid(type, height));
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
            return look;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return entityId == 7 && camera != null && camera.firstPerson();
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public boolean self(UUID entity) {
            return ME.equals(entity);
        }

        @Override
        public boolean rightHanded(int entityId) {
            return rightHanded;
        }

        @Override
        public double bodyYaw(int entityId) {
            return bodyYaw;
        }

        @Override
        public Id vehicleType(int entityId) {
            return vehicle;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return tops.getOrDefault(x + "," + y + "," + z, Double.NaN);
        }

        @Override
        public CueKit.Fluid fluid(int x, int y, int z) {
            return fluids.get(x + "," + y + "," + z);
        }

        @Override
        public ParticleSpec item(Id type) {
            return type.equals(Id.minecraft("apple")) ? new ParticleSpec(Id.minecraft("item"), new ParticleData.Color(new Rgb(1, 1, 1))) : null;
        }

        @Override
        public CueKit.Blade blade(int entityId) {
            return entityId == 7 ? blade : null;
        }

        @Override
        public CueKit.Blade blade(UUID entity) {
            return entity.equals(bladeOf) ? blade : null;
        }
    }

    private static CueKit kit(World world, Vec3 anchor, FxArgs args) {
        return new CueKit(world, 0, 10, false, anchor, args, 7, Id.adapt("agility"), new Random(5));
    }

    private static CueKit located(World world, Vec3 anchor, FxArgs args) {
        return new CueKit(world, 0, 10, false, anchor, args, -1, Id.adapt("agility"), new Random(5));
    }

    /** A camera at {@code eye} looking south and level, 70 degrees tall on a square screen. */
    private static CueKit.Camera southCamera(Vec3 eye, boolean firstPerson) {
        return new CueKit.Camera(new UiCamera(eye.x(), eye.y(), eye.z(), 0.0F, 0.0F, 70.0D), 900, 900, firstPerson);
    }

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x(), actual.x(), EPS, "x of " + actual);
        assertEquals(expected.y(), actual.y(), EPS, "y of " + actual);
        assertEquals(expected.z(), actual.z(), EPS, "z of " + actual);
    }

    @Test
    void contactIsTheServersPointElseTheAnchor() {
        World world = new World();
        Vec3 anchor = new Vec3(10.0D, 64.0D, 10.0D);
        Vec3 hit = new Vec3(11.2D, 65.1D, 10.4D);

        assertEquals(hit, kit(world, anchor, FxArgs.builder().vector(CueKit.CONTACT, hit).build()).contact());
        assertEquals(anchor, kit(world, anchor, FxArgs.EMPTY).contact());
    }

    @Test
    void groundIsTheTopFaceUnderTheAnchorLiftedClearOfIt() {
        World world = new World();
        world.solid(10, 62, 10, 1.0D);
        world.solid(10, 63, 10, 1.0D);
        Vec3 ground = kit(world, new Vec3(10.5D, 65.7D, 10.5D), FxArgs.EMPTY).ground();

        assertVec(new Vec3(10.5D, 64.0D + CueKit.GROUND_LIFT, 10.5D), ground);
    }

    @Test
    void groundFollowsSlabsAndBuriedAnchorsAndIgnoresCanopiesOverhead() {
        World world = new World();
        world.solid(0, 63, 0, 0.5D);
        world.solid(0, 66, 0, 1.0D);
        assertEquals(63.5D + CueKit.GROUND_LIFT, kit(world, new Vec3(0.5D, 63.5D, 0.5D), FxArgs.EMPTY).ground().y(), EPS,
                "the slab under the feet, not the leaves above");

        World buried = new World();
        buried.solid(0, 62, 0, 1.0D);
        buried.solid(0, 63, 0, 1.0D);
        assertEquals(64.0D + CueKit.GROUND_LIFT, kit(buried, new Vec3(0.5D, 63.2D, 0.5D), FxArgs.EMPTY).ground().y(), EPS,
                "an anchor sunk into the block comes up to its top face");
    }

    @Test
    void groundAtFindsEachPointsOwnSurfaceOrNothingOutOfReach() {
        World world = new World();
        world.solid(0, 63, 0, 1.0D);
        world.solid(3, 61, 0, 1.0D);
        CueKit kit = kit(world, new Vec3(0.5D, 64.0D, 0.5D), FxArgs.EMPTY);

        assertVec(new Vec3(3.5D, 62.0D + CueKit.GROUND_LIFT, 0.5D), kit.groundAt(new Vec3(3.5D, 64.0D, 0.5D)));
        assertNull(kit.groundAt(new Vec3(8.5D, 64.0D, 0.5D)), "no block within reach");
        world.solid(5, 64 - CueKit.GROUND_REACH - 1, 0, 1.0D);
        assertNull(kit.groundAt(new Vec3(5.5D, 64.0D, 0.5D)), "a floor below the reach is not found");
        assertVec(new Vec3(5.5D, 64.0D - CueKit.GROUND_REACH + CueKit.GROUND_LIFT, 0.5D),
                kit.groundAt(new Vec3(5.5D, 64.0D, 0.5D), CueKit.GROUND_REACH + 1));
    }

    @Test
    void groundOverNothingStaysAtTheAnchor() {
        World world = new World();
        Vec3 anchor = new Vec3(0.5D, 90.0D, 0.5D);
        assertEquals(anchor, kit(world, anchor, FxArgs.EMPTY).ground());
    }

    @Test
    void nearCameraFadesInsideTheRadius() {
        World world = new World();
        Vec3 eye = new Vec3(0.0D, 65.62D, 0.0D);
        world.camera = southCamera(eye, true);
        CueKit kit = kit(world, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY);

        assertEquals(1.0D, kit.nearCamera(eye.add(0.0D, 0.0D, 2.0D)), EPS);
        assertEquals(1.0D, kit.nearCamera(eye.add(0.0D, 0.0D, CueKit.NEAR_CAMERA)), EPS);
        assertEquals(0.0D, kit.nearCamera(eye.add(0.0D, 0.0D, 0.3D)), EPS);
        assertEquals(0.5D, kit.nearCamera(eye.add(0.0D, 0.0D, 1.0D)), EPS);
        assertEquals(0.5D, kit.nearCamera(eye.add(0.0D, 0.0D, 2.0D), 3.0D), EPS, "a wider radius fades further out");
    }

    @Test
    void nearCameraWithoutACameraLeavesEverythingDrawn() {
        World world = new World();
        CueKit kit = kit(world, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY);
        assertEquals(1.0D, kit.nearCamera(new Vec3(0.0D, 64.0D, 0.0D)), EPS);
        assertFalse(kit.inCentreThird(new Vec3(0.0D, 64.0D, 3.0D)));
    }

    @Test
    void centreThirdIsTheMiddleOfTheViewInFront() {
        World world = new World();
        Vec3 eye = new Vec3(0.0D, 65.62D, 0.0D);
        world.camera = southCamera(eye, true);
        CueKit kit = kit(world, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY);

        assertTrue(kit.inCentreThird(eye.add(0.0D, 0.0D, 3.0D)), "on the crosshair");
        assertFalse(kit.inCentreThird(eye.add(0.0D, 0.0D, -3.0D)), "behind the camera");
        double edge = Math.tan(Math.toRadians(35.0D)) / 3.0D * 3.0D;
        assertTrue(kit.inCentreThird(eye.add(0.0D, edge * 0.9D, 3.0D)));
        assertFalse(kit.inCentreThird(eye.add(0.0D, -edge * 1.1D, 3.0D)), "below the centre third");
        assertFalse(kit.inCentreThird(eye.add(-edge * 1.1D, 0.0D, 3.0D)), "right of the centre third");
    }

    @Test
    void firstPersonFadeOnlyTouchesTheActorsOwnView() {
        World world = new World();
        Vec3 eye = new Vec3(0.0D, 65.62D, 0.0D);
        world.camera = southCamera(eye, false);
        CueKit kit = kit(world, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY);
        assertEquals(1.0D, kit.firstPersonFade(eye.add(0.0D, 0.0D, 0.5D)), EPS, "third person draws it whole");

        world.camera = southCamera(eye, true);
        assertEquals(0.0D, kit.firstPersonFade(eye.add(0.0D, 0.0D, 3.0D)), EPS, "in the centre third");
        assertEquals(0.5D, kit.firstPersonFade(eye.add(new Vec3(-0.8D, -0.5D, 0.33D).normalize())), 1.0E-6D,
                "a block from the camera, off centre");
        assertEquals(1.0D, kit.firstPersonFade(eye.add(2.5D, -1.5D, 2.0D)), EPS, "far and off centre");
    }

    @Test
    void handSideFollowsTheMainArmAndTheLook() {
        World world = new World();
        world.look = new Vec3(0.0D, -0.6D, 1.0D);
        CueKit kit = kit(world, new Vec3(0.0D, 64.0D, 0.0D), FxArgs.EMPTY);

        assertVec(new Vec3(-1.0D, 0.0D, 0.0D), kit.handSide(true));
        assertVec(new Vec3(1.0D, 0.0D, 0.0D), kit.handSide(false));
        world.rightHanded = false;
        assertVec(new Vec3(1.0D, 0.0D, 0.0D), kit.handSide(true));
    }

    @Test
    void handSideWithoutAnEntityIsRightHanded() {
        World world = new World();
        world.rightHanded = false;
        FxArgs east = FxArgs.builder().vector("direction", new Vec3(1.0D, 0.0D, 0.0D)).build();
        assertVec(new Vec3(0.0D, 0.0D, 1.0D), located(world, Vec3.ZERO, east).handSide(true));
    }

    @Test
    void handPointAndToolHeadSitAtTheMainHand() {
        World world = new World();
        world.look = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 feet = new Vec3(0.0D, 64.0D, 0.0D);
        CueKit kit = kit(world, feet, FxArgs.EMPTY);

        assertVec(feet.add(-FxAnchors.HAND_SIDE, FxAnchors.HAND_HEIGHT, FxAnchors.HAND_FORWARD), kit.handPoint(true));
        assertVec(feet.add(FxAnchors.HAND_SIDE, FxAnchors.HAND_HEIGHT, FxAnchors.HAND_FORWARD), kit.handPoint(false));
        assertVec(feet.add(-0.3D, 1.1D, 0.55D), kit.toolHead());
        Vec3 axis = kit.toolAxis();
        assertEquals(1.0D, axis.length(), EPS);
        assertEquals(Math.sin(Math.toRadians(35.0D)), axis.y(), EPS);
        assertEquals(-Math.cos(Math.toRadians(35.0D)), axis.x(), EPS, "leans out to the main-hand side");
    }

    @Test
    void shieldPointSitsAtTheShieldHandLikeTheServersShieldAnchor() {
        World world = new World();
        world.look = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 feet = new Vec3(0.0D, 64.0D, 0.0D);

        assertVec(feet.add(FxAnchors.SHIELD_SIDE, FxAnchors.SHIELD_HEIGHT, FxAnchors.SHIELD_FORWARD),
                kit(world, feet, FxArgs.EMPTY).shieldPoint(false));
        world.rightHanded = false;
        assertVec(feet.add(-FxAnchors.SHIELD_SIDE, FxAnchors.SHIELD_HEIGHT, FxAnchors.SHIELD_FORWARD),
                kit(world, feet, FxArgs.EMPTY).shieldPoint(false));
    }

    @Test
    void handViewSitsLowOnTheMainArmSideOfTheFirstPersonScreen() {
        World world = new World();
        Vec3 eye = new Vec3(0.0D, 65.62D, 0.0D);
        world.camera = southCamera(eye, true);
        Vec3 right = new Vec3(-1.0D, 0.0D, 0.0D);

        Vec3 main = kit(world, Vec3.ZERO, FxArgs.EMPTY).handView(true);
        assertVec(eye.add(0.0D, -CueKit.VIEW_DROP, CueKit.VIEW_FORWARD).add(right.multiply(CueKit.VIEW_SIDE)), main);
        Vec3 off = kit(world, Vec3.ZERO, FxArgs.EMPTY).handView(false);
        assertVec(eye.add(0.0D, -CueKit.VIEW_DROP, CueKit.VIEW_FORWARD).add(right.multiply(-CueKit.VIEW_SIDE)), off);

        world.rightHanded = false;
        assertVec(off, kit(world, Vec3.ZERO, FxArgs.EMPTY).handView(true));
        world.camera = null;
        assertNull(kit(world, Vec3.ZERO, FxArgs.EMPTY).handView(true));
    }

    @Test
    void selfChecksReadTheEntityArgumentAndTheCamera() {
        World world = new World();
        FxArgs mine = FxArgs.builder().entity("to", ME).build();
        FxArgs theirs = FxArgs.builder().entity("to", OTHER).build();

        assertTrue(kit(world, Vec3.ZERO, mine).isSelf("to"));
        assertFalse(kit(world, Vec3.ZERO, theirs).isSelf("to"));
        assertFalse(kit(world, Vec3.ZERO, FxArgs.EMPTY).isSelf("to"));
        assertFalse(kit(world, Vec3.ZERO, mine).firstPersonSelf("to"), "no camera");
        world.camera = southCamera(Vec3.ZERO, false);
        assertFalse(kit(world, Vec3.ZERO, mine).firstPersonSelf("to"), "third person");
        world.camera = southCamera(Vec3.ZERO, true);
        assertTrue(kit(world, Vec3.ZERO, mine).firstPersonSelf("to"));
        assertFalse(kit(world, Vec3.ZERO, theirs).firstPersonSelf("to"));
    }

    @Test
    void fluidIsTheFluidOfTheBlockHoldingThePoint() {
        World world = new World();
        world.fluid(2, 60, 2, Id.minecraft("lava"), 0.875D);
        CueKit kit = kit(world, Vec3.ZERO, FxArgs.EMPTY);

        assertEquals(Id.minecraft("lava"), kit.fluid(new Vec3(2.3D, 60.95D, 2.9D)));
        assertNull(kit.fluid(new Vec3(2.3D, 61.1D, 2.9D)));
    }

    @Test
    void surfaceIsTheTopOfThatFluidWithOpenAirAbove() {
        World world = new World();
        for (int y = 58; y <= 60; y++) {
            world.fluid(0, y, 0, Id.minecraft("lava"), y == 60 ? 0.875D : 1.0D);
        }
        CueKit deep = kit(world, new Vec3(0.5D, 58.2D, 0.5D), FxArgs.EMPTY);

        assertVec(new Vec3(0.5D, 60.875D + CueKit.GROUND_LIFT, 0.5D), deep.surface(Id.minecraft("lava"), 3));
        assertNull(deep.surface(Id.minecraft("lava"), 1), "the surface is further up than allowed");
        assertNull(deep.surface(Id.minecraft("water"), 3), "another fluid");
        world.solid(0, 61, 0, 1.0D);
        assertNull(deep.surface(Id.minecraft("lava"), 3), "a roof over the lava is not open air");
    }

    @Test
    void bodyYawPrefersTheBodyThenTheLook() {
        World world = new World();
        world.look = new Vec3(-1.0D, 0.0D, 0.0D);
        CueKit kit = kit(world, Vec3.ZERO, FxArgs.EMPTY);
        assertEquals(90.0D, kit.bodyYaw(), EPS, "looking west is Minecraft yaw 90");
        world.bodyYaw = 135.0D;
        assertEquals(135.0D, kit.bodyYaw(), EPS);
    }

    @Test
    void vehicleTypeAndBladeComeFromTheSink() {
        World world = new World();
        CueKit kit = kit(world, Vec3.ZERO, FxArgs.builder().entity("attacker", OTHER).build());
        assertNull(kit.vehicleType());
        assertNull(kit.blade());
        world.vehicle = Id.minecraft("pig");
        world.blade = new CueKit.Blade(Vec3.ZERO, Vec3.UP, null, false);
        world.bladeOf = OTHER;
        assertEquals(Id.minecraft("pig"), kit.vehicleType());
        assertSame(world.blade, kit.blade());
        assertSame(world.blade, kit.blade("attacker"));
        assertNull(kit.blade("missing"));
        assertNull(located(world, Vec3.ZERO, FxArgs.EMPTY).blade(), "no followed entity");
    }

    @Test
    void itemBrushIsTheItemsCrackElseItsBlocksCrack() {
        World world = new World();
        CueKit kit = kit(world, Vec3.ZERO, FxArgs.EMPTY);

        assertEquals(Id.minecraft("item"), kit.item(Id.minecraft("apple")).spec().type());
        CueKit.Brush unknown = kit.item(Id.minecraft("fire"));
        assertEquals(Id.minecraft("block"), unknown.spec().type());
        ParticleData.Block crack = assertInstanceOf(ParticleData.Block.class, unknown.spec().data());
        assertEquals(Id.minecraft("fire"), crack.state().type());
    }
}
