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
        BoltStreak.add(lines, Vec3.ZERO, path);
        double length = 0.0D;
        for (double[] line : lines) {
            length += Math.abs(line[3] - line[0]);
        }
        assertEquals(BoltStreak.LENGTH, length, 1.0E-6D);
        int first = (int) ((long) lines.get(0)[6] >>> 24) & 0xFF;
        int last = (int) ((long) lines.get(lines.size() - 1)[6] >>> 24) & 0xFF;
        assertTrue(first > last);
        assertTrue(lines.get(0)[7] > lines.get(lines.size() - 1)[7]);
    }

    @Test
    void repeatedPointsOfARestingBoltDrawNothing() {
        Vec3 rest = new Vec3(4.0D, 5.0D, 6.0D);
        List<double[]> lines = new ArrayList<>();
        BoltStreak.add(lines, rest, List.of(rest, rest, rest));
        assertTrue(lines.isEmpty());
    }
}
