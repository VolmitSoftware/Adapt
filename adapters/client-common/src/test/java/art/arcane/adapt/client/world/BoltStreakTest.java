package art.arcane.adapt.client.world;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoltStreakTest {
    @Test
    void curvePassesThroughEveryPathPoint() {
        Vec3 head = new Vec3(0.0D, 0.0D, 0.0D);
        List<Vec3> path = List.of(new Vec3(1.0D, 0.0D, 0.0D), new Vec3(2.0D, 1.0D, 0.0D), new Vec3(3.0D, 1.0D, 1.0D));
        List<Vec3> curve = BoltStreak.curve(head, path);
        assertEquals(3 * BoltStreak.SUBDIVISIONS + 1, curve.size());
        assertEquals(head, curve.get(0));
        assertTrue(curve.get(BoltStreak.SUBDIVISIONS).distanceSquared(path.get(0)) < 1.0E-12D);
        assertEquals(path.get(2), curve.get(curve.size() - 1));
    }

    @Test
    void streakStopsAtItsLengthAndFadesTowardTheTail() {
        List<Vec3> path = new ArrayList<>();
        for (int index = 1; index <= 6; index++) {
            path.add(new Vec3(index * 3.0D, 0.0D, 0.0D));
        }
        List<double[]> lines = new ArrayList<>();
        BoltStreak.add(lines, Vec3.ZERO, path, BoltStyle.DEFAULT);
        double length = 0.0D;
        for (double[] line : lines) {
            length += Math.abs(line[3] - line[0]);
        }
        assertEquals(BoltStyle.DEFAULT.length(), length, 1.0E-6D);
        int first = (int) ((long) lines.get(0)[6] >>> 24) & 0xFF;
        int last = (int) ((long) lines.get(lines.size() - 1)[6] >>> 24) & 0xFF;
        assertTrue(first > last);
        assertTrue(lines.get(0)[7] > lines.get(lines.size() - 1)[7]);
    }

    @Test
    void repeatedPointsOfARestingBoltDrawNothing() {
        Vec3 rest = new Vec3(4.0D, 5.0D, 6.0D);
        List<double[]> lines = new ArrayList<>();
        BoltStreak.add(lines, rest, List.of(rest, rest, rest), BoltStyle.DEFAULT);
        assertTrue(lines.isEmpty());
    }

    @Test
    void theDefaultStyleIsTheRedHomingStreak() {
        assertEquals(new BoltStyle(0xC0081C, 0xFF6A4A, 7.0D, 255, 6.0F, 1.5F), BoltStyle.DEFAULT);
    }

    @Test
    void aStyleSetsTheStreaksLengthColoursAlphaAndWidth() {
        List<Vec3> path = new ArrayList<>();
        for (int index = 1; index <= 6; index++) {
            path.add(new Vec3(index * 3.0D, 0.0D, 0.0D));
        }
        BoltStyle bone = new BoltStyle(0x3A3A3A, 0xE8E0C8, 3.0D, 128, 4.0F, 1.0F);
        List<double[]> lines = new ArrayList<>();
        BoltStreak.add(lines, Vec3.ZERO, path, bone);

        double length = 0.0D;
        for (double[] line : lines) {
            length += Math.abs(line[3] - line[0]);
        }
        assertEquals(3.0D, length, 1.0E-6D);
        long head = (long) lines.get(0)[6];
        assertTrue(((head >>> 24) & 0xFF) <= 128);
        int rgb = (int) (head & 0xFFFFFF);
        assertTrue(Math.abs(((rgb >> 16) & 0xFF) - 0xE8) < 0x30, "the head is near the head colour");
        assertTrue(lines.get(0)[7] <= 4.0F && lines.get(lines.size() - 1)[7] >= 1.0F);
    }
}
