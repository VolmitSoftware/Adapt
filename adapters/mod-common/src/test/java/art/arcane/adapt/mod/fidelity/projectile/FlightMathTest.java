package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlightMathTest {
    private static final double EPSILON = 1.0E-9D;

    @Test
    void integrateAppliesDragThenGravity() {
        Vec3 next = FlightMath.integrate(new Vec3(1.0D, 0.0D, 0.0D), 0.05D, 0.1D);
        assertEquals(0.9D, next.x(), EPSILON);
        assertEquals(-0.05D, next.y(), EPSILON);
    }

    @Test
    void spinWrapsBothWays() {
        assertEquals(10.0F, FlightMath.spin(350.0F, 20.0D), 1.0E-4F);
        assertEquals(350.0F, FlightMath.spin(10.0F, -20.0D), 1.0E-4F);
    }

    @Test
    void turnIsCappedAndKeepsSpeed() {
        Vec3 velocity = new Vec3(2.0D, 0.0D, 0.0D);
        Vec3 turned = FlightMath.turnToward(velocity, new Vec3(0.0D, 0.0D, 1.0D), 10.0D);
        assertEquals(2.0D, turned.length(), 1.0E-9D);
        double degrees = Math.toDegrees(Math.acos(turned.normalize().dot(new Vec3(1.0D, 0.0D, 0.0D))));
        assertEquals(10.0D, degrees, 1.0E-6D);
        Vec3 snapped = FlightMath.turnToward(velocity, new Vec3(1.0D, 0.0D, 0.05D), 10.0D);
        assertEquals(0.0D, snapped.normalize().subtract(new Vec3(1.0D, 0.0D, 0.05D).normalize()).length(), 1.0E-9D);
    }

    @Test
    void turnAroundFromStraightBehindStillTurns() {
        Vec3 turned = FlightMath.turnToward(new Vec3(1.0D, 0.0D, 0.0D), new Vec3(-1.0D, 0.0D, 0.0D), 30.0D);
        assertEquals(Math.cos(Math.toRadians(30.0D)), turned.x(), 1.0E-9D);
    }

    @Test
    void homingReachesATargetFarOffTheReleaseLine() {
        Vec3 target = new Vec3(9.0D, 0.0D, 16.0D);
        Vec3 position = Vec3.ZERO;
        double yaw = Math.toRadians(50.0D);
        Vec3 velocity = new Vec3(-Math.sin(yaw) * 3.0D, 0.0D, Math.cos(yaw) * 3.0D);
        double closest = Double.MAX_VALUE;
        for (int tick = 0; tick < 40; tick++) {
            velocity = FlightMath.home(velocity, target.subtract(position), 10.0D);
            position = position.add(velocity);
            closest = Math.min(closest, position.distance(target));
        }
        assertTrue(closest < 1.5D, "closest " + closest);
    }

    @Test
    void homingKeepsTheBaseTurnWhenFar() {
        Vec3 turned = FlightMath.home(new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, 100.0D), 10.0D);
        double degrees = Math.toDegrees(Math.acos(turned.normalize().dot(new Vec3(1.0D, 0.0D, 0.0D))));
        assertEquals(10.0D, degrees, 1.0E-6D);
        assertEquals(new Vec3(1.0D, 0.0D, 0.0D), FlightMath.home(new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, 1.0D), 0.0D));
    }

    @Test
    void reflectMirrorsTheNormalComponent() {
        Vec3 bounced = FlightMath.reflect(new Vec3(1.0D, -1.0D, 0.0D), Vec3.UP, 0.5D);
        assertEquals(new Vec3(0.5D, 0.5D, 0.0D), bounced);
    }

    @Test
    void steerHomeReachesWithoutOvershoot() {
        Vec3 position = new Vec3(0.0D, 0.0D, 0.0D);
        Vec3 home = new Vec3(0.0D, 0.0D, 0.5D);
        Vec3 velocity = FlightMath.steerHome(position, home, Vec3.ZERO, 1.4D, 25.0D);
        assertEquals(0.5D, velocity.length(), EPSILON);
        Vec3 away = FlightMath.steerHome(new Vec3(10.0D, 0.0D, 0.0D), Vec3.ZERO, new Vec3(1.0D, 0.0D, 0.0D), 1.4D, 25.0D);
        assertEquals(1.4D, away.length(), EPSILON);
        assertEquals(Math.cos(Math.toRadians(25.0D)), away.normalize().x(), 1.0E-9D);
    }

    @Test
    void ropeKeepsTheHookWithinLength() {
        Vec3 anchor = new Vec3(0.0D, 10.0D, 0.0D);
        Vec3 position = new Vec3(0.0D, 5.0D, 0.0D);
        Vec3 velocity = FlightMath.rope(position, new Vec3(1.0D, -1.0D, 0.0D), anchor, 5.0D);
        assertEquals(5.0D, position.add(velocity).distance(anchor), 1.0E-9D);
        Vec3 slack = FlightMath.rope(position, new Vec3(0.0D, 1.0D, 0.0D), anchor, 5.0D);
        assertEquals(new Vec3(0.0D, 1.0D, 0.0D), slack);
    }

    @Test
    void sagDropsTheMiddleByHalfTheSlack() {
        List<Vec3> points = FlightMath.sag(Vec3.ZERO, new Vec3(4.0D, 0.0D, 0.0D), 6.0D, 4);
        assertEquals(5, points.size());
        assertEquals(Vec3.ZERO, points.get(0));
        assertEquals(new Vec3(4.0D, 0.0D, 0.0D), points.get(4));
        assertEquals(-1.0D, points.get(2).y(), EPSILON);
        assertTrue(FlightMath.sag(Vec3.ZERO, new Vec3(4.0D, 0.0D, 0.0D), 3.0D, 4).get(2).y() == 0.0D);
    }

    @Test
    void lerpAngleTakesTheShortWay() {
        assertEquals(360.0F, FlightMath.lerpAngle(350.0F, 10.0F, 0.5F), 1.0E-4F);
        assertEquals(15.0F, FlightMath.lerpAngle(10.0F, 20.0F, 0.5F), 1.0E-4F);
    }
}
