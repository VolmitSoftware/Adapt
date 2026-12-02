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

    @AfterEach
    void forget() {
        SeekTrails.advance(Long.MAX_VALUE);
        ProjectileClient.reset();
    }

    @Test
    void anArrowCarryingTheCueIsDrawnAsAStreakInsteadOfItsModel() {
        SeekTrails.advance(100L);
        SeekTrails.hold(ARROW);
        List<double[]> lines = new ArrayList<>();
        for (int tick = 0; tick < 4; tick++) {
            assertTrue(SeekTrails.advance(100L + tick).contains(ARROW));
            SeekTrails.hold(ARROW);
            lines.clear();
            SeekTrails.draw(lines, ARROW, new Vec3(0.0D, 64.0D, tick * 2.0D), new Vec3(0.0D, 64.0D, tick * 2.0D + 1.0D));
        }
        assertTrue(SeekTrails.hides(ARROW));
        assertFalse(lines.isEmpty());
        assertTrue(lines.get(0)[7] > lines.get(lines.size() - 1)[7]);
    }

    @Test
    void anArrowNoLongerHeldGetsItsModelBackAndLosesItsTrail() {
        SeekTrails.advance(200L);
        SeekTrails.hold(ARROW);
        SeekTrails.draw(new ArrayList<>(), ARROW, new Vec3(0.0D, 64.0D, 0.0D), new Vec3(0.0D, 64.0D, 1.0D));
        SeekTrails.draw(new ArrayList<>(), ARROW, new Vec3(0.0D, 64.0D, 2.0D), new Vec3(0.0D, 64.0D, 3.0D));

        assertTrue(SeekTrails.advance(200L + SeekTrails.STALE_TICKS).contains(ARROW));
        assertFalse(SeekTrails.advance(201L + SeekTrails.STALE_TICKS).contains(ARROW));
        assertFalse(SeekTrails.hides(ARROW));
        assertEquals(1, ProjectileClient.trail(ARROW, new Vec3(0.0D, 64.0D, 9.0D)).size());
    }
}
