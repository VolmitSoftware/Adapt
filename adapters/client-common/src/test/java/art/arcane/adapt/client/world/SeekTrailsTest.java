package art.arcane.adapt.client.world;

import art.arcane.adapt.client.projectile.ProjectileClient;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeekTrailsTest {
    private static final int ARROW = 41;
    private static final Vec3 FAR = new Vec3(500.0D, 64.0D, 0.0D);

    @AfterEach
    void forget() {
        SeekTrails.advance(Long.MAX_VALUE);
        ProjectileClient.reset();
    }

    @Test
    void anArrowCarryingTheCueIsDrawnAsAStreakInsteadOfItsModel() {
        SeekTrails.advance(100L);
        SeekTrails.hold(ARROW, BoltStyle.DEFAULT);
        List<double[]> lines = new ArrayList<>();
        for (int tick = 0; tick < 4; tick++) {
            assertTrue(SeekTrails.advance(100L + tick).contains(ARROW));
            SeekTrails.hold(ARROW, BoltStyle.DEFAULT);
            lines.clear();
            SeekTrails.draw(lines, ARROW, new Vec3(0.0D, 64.0D, tick * 2.0D), new Vec3(0.0D, 64.0D, tick * 2.0D + 1.0D), FAR);
        }
        assertTrue(SeekTrails.hides(ARROW));
        assertFalse(lines.isEmpty());
        assertTrue(lines.get(0)[7] > lines.get(lines.size() - 1)[7]);
    }

    @Test
    void anArrowNoLongerHeldGetsItsModelBackAndLosesItsTrail() {
        SeekTrails.advance(200L);
        SeekTrails.hold(ARROW, BoltStyle.DEFAULT);
        SeekTrails.draw(new ArrayList<>(), ARROW, new Vec3(0.0D, 64.0D, 0.0D), new Vec3(0.0D, 64.0D, 1.0D), FAR);
        SeekTrails.draw(new ArrayList<>(), ARROW, new Vec3(0.0D, 64.0D, 2.0D), new Vec3(0.0D, 64.0D, 3.0D), FAR);

        assertTrue(SeekTrails.advance(200L + SeekTrails.STALE_TICKS).contains(ARROW));
        assertFalse(SeekTrails.advance(201L + SeekTrails.STALE_TICKS).contains(ARROW));
        assertFalse(SeekTrails.hides(ARROW));
        assertEquals(1, ProjectileClient.trail(ARROW, new Vec3(0.0D, 64.0D, 9.0D)).size());
    }

    @Test
    void theStreakDrawsInTheColoursItsCueSent() {
        BoltStyle green = new BoltStyle(0x9FD89A, 0xFF6A4A, 7.0D, 255, 6.0F, 1.5F);
        List<double[]> lines = fly(300L, green, FAR);
        assertFalse(lines.isEmpty());
        assertEquals(0x9FD89A, BoltStreak.blend(0x9FD89A, 0xFF6A4A, 0.0D));
        int tail = (int) ((long) lines.get(lines.size() - 1)[6] & 0xFFFFFFL);
        int head = (int) ((long) lines.get(0)[6] & 0xFFFFFFL);
        assertTrue(((tail >> 8) & 0xFF) > ((head >> 8) & 0xFF), "tail leans to the green fletching");
    }

    @Test
    void noPartOfTheStreakIsDrawnWithinTwoBlocksOfTheCamera() {
        Vec3 camera = new Vec3(0.0D, 64.0D, 0.0D);
        List<double[]> lines = fly(400L, BoltStyle.DEFAULT, camera);
        assertFalse(lines.isEmpty());
        for (double[] line : lines) {
            assertTrue(new Vec3(line[0], line[1], line[2]).distanceSquared(camera) >= 4.0D - 1.0E-9D);
            assertTrue(new Vec3(line[3], line[4], line[5]).distanceSquared(camera) >= 4.0D - 1.0E-9D);
        }
    }

    private static List<double[]> fly(long start, BoltStyle style, Vec3 camera) {
        SeekTrails.advance(start);
        List<double[]> lines = new ArrayList<>();
        for (int tick = 0; tick < 4; tick++) {
            SeekTrails.advance(start + tick);
            SeekTrails.hold(ARROW, style);
            lines.clear();
            SeekTrails.draw(lines, ARROW, new Vec3(0.0D, 64.0D, tick * 1.5D), new Vec3(0.0D, 64.0D, tick * 1.5D + 1.5D), camera);
        }
        return lines;
    }
}
