package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HookFlightTest {
    @Test
    void latchesOnTheWallAndHoldsTheSwingToLength() {
        Vec3 owner = new Vec3(0.0D, 2.0D, 0.0D);
        HookFlight hook = new HookFlight(owner, new Vec3(1.5D, 0.5D, 0.0D), 20.0D, -1);
        FakeWorld world = new FakeWorld(-100.0D, 6.0D);
        for (int i = 0; i < 10 && hook.phase() == HookFlight.Phase.FLYING; i++) {
            hook.step(world, owner);
        }
        assertEquals(HookFlight.Phase.LATCHED, hook.phase());
        assertEquals(6.0D, hook.anchor().x(), 1.0E-9D);
        double length = hook.length();
        Vec3 swung = hook.swing(owner, new Vec3(-3.0D, -2.0D, 0.0D));
        assertEquals(length, owner.add(swung).distance(hook.anchor()), 1.0E-9D);
        hook.reel(100.0D);
        assertEquals(HookFlight.MIN_LENGTH, hook.length(), 1.0E-9D);
    }

    @Test
    void snapsWhenItFliesPastItsRope() {
        Vec3 owner = Vec3.ZERO;
        HookFlight hook = new HookFlight(owner, new Vec3(2.0D, 0.0D, 0.0D), 5.0D, -1);
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN);
        for (int i = 0; i < 10; i++) {
            hook.step(world, owner);
        }
        assertEquals(HookFlight.Phase.DONE, hook.phase());
        assertNull(hook.anchor());
    }
}
