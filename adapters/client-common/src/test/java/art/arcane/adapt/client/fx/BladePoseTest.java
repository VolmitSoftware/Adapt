package art.arcane.adapt.client.fx;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BladePoseTest {
    private static final double EPS = 1.0E-9D;
    private static final Vec3 FEET = new Vec3(0.0D, 64.0D, 0.0D);
    private static final Vec3 EYE = new Vec3(0.0D, 65.62D, 0.0D);

    private static BladePose pose(float swing, boolean rightHanded, boolean firstPerson, double fov) {
        return new BladePose(EYE, FEET, 0.0F, 0.0F, 0.0F, swing, rightHanded, firstPerson, fov);
    }

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x(), actual.x(), EPS, "x of " + actual);
        assertEquals(expected.y(), actual.y(), EPS, "y of " + actual);
        assertEquals(expected.z(), actual.z(), EPS, "z of " + actual);
    }

    @Test
    void thirdPersonBladeRestsAtTheMainHandOnTheBody() {
        CueKit.Blade blade = pose(0.0F, true, false, 70.0D).blade();

        assertVec(FEET.add(-0.33D, 0.66D, 0.20D), blade.hilt());
        Vec3 along = blade.tip().subtract(blade.hilt());
        assertEquals(0.70D, along.length(), EPS);
        assertEquals(Math.sin(Math.toRadians(35.0D)), along.normalize().y(), EPS);
        assertVec(FEET.add(0.33D, 0.66D, 0.20D), blade.offHand());
        assertTrue(!blade.firstPerson());
    }

    @Test
    void leftHandedBladeIsMirrored() {
        CueKit.Blade blade = pose(0.0F, false, false, 70.0D).blade();
        assertVec(FEET.add(0.33D, 0.66D, 0.20D), blade.hilt());
        assertVec(FEET.add(-0.33D, 0.66D, 0.20D), blade.offHand());
    }

    @Test
    void thirdPersonSwingDropsTheTipAndPushesTheHiltForward() {
        CueKit.Blade rest = pose(0.0F, true, false, 70.0D).blade();
        CueKit.Blade mid = pose(0.5F, true, false, 70.0D).blade();

        assertEquals(rest.hilt().z() + 0.25D, mid.hilt().z(), EPS);
        assertTrue(mid.tip().subtract(mid.hilt()).y() < rest.tip().subtract(rest.hilt()).y(), "tip turns down");
        assertTrue(mid.tip().x() > rest.tip().x(), "tip turns toward the body centre");
        assertEquals(0.70D, mid.tip().subtract(mid.hilt()).length(), EPS);
    }

    @Test
    void firstPersonBladeSitsAtTheLowerRightOfTheView() {
        CueKit.Blade blade = pose(0.0F, true, true, 70.0D).blade();

        assertVec(EYE.add(-0.50D, -0.42D, 0.70D), blade.hilt());
        assertVec(EYE.add(-0.42D, -0.08D, 0.95D), blade.tip());
        assertNull(blade.offHand(), "no first-person off hand");
        assertTrue(blade.firstPerson());
    }

    @Test
    void firstPersonBladeScalesWithTheFieldOfView() {
        CueKit.Blade wide = pose(0.0F, true, true, 110.0D).blade();
        double scale = Math.tan(Math.toRadians(55.0D)) / Math.tan(Math.toRadians(35.0D));

        assertVec(EYE.add(-0.50D * scale, -0.42D * scale, 0.70D), wide.hilt());
    }

    @Test
    void firstPersonSwingMovesTheBlade() {
        CueKit.Blade rest = pose(0.0F, true, true, 70.0D).blade();
        CueKit.Blade mid = pose(0.5F, true, true, 70.0D).blade();

        assertNotNull(mid.tip());
        assertTrue(mid.hilt().x() > rest.hilt().x(), "the hand swings in toward the centre");
        assertTrue(mid.tip().subtract(mid.hilt()).normalize().y() < rest.tip().subtract(rest.hilt()).normalize().y(),
                "the blade turns down");
        assertEquals(rest.tip().subtract(rest.hilt()).length(), mid.tip().subtract(mid.hilt()).length(), EPS);
    }
}
