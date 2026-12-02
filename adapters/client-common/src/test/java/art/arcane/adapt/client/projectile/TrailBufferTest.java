package art.arcane.adapt.client.projectile;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrailBufferTest {
    @Test
    void keepsTheNewestPointsFirstAndSkipsRepeats() {
        TrailBuffer trail = new TrailBuffer(3);
        trail.push(new Vec3(1.0D, 0.0D, 0.0D));
        trail.push(new Vec3(1.0D, 0.0D, 0.0D));
        trail.push(new Vec3(2.0D, 0.0D, 0.0D));
        trail.push(new Vec3(3.0D, 0.0D, 0.0D));
        trail.push(new Vec3(4.0D, 0.0D, 0.0D));
        List<Vec3> points = trail.points();
        assertEquals(3, points.size());
        assertEquals(4.0D, points.get(0).x(), 1.0E-9D);
        assertEquals(2.0D, points.get(2).x(), 1.0E-9D);
    }

    @Test
    void taperRunsFromFullToNothing() {
        TrailBuffer trail = new TrailBuffer(5);
        for (int i = 0; i < 5; i++) {
            trail.push(new Vec3(i, 0.0D, 0.0D));
        }
        assertEquals(1.0F, trail.taper(0), 1.0E-6F);
        assertEquals(0.0F, trail.taper(4), 1.0E-6F);
    }
}
