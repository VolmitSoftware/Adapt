package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThrownFlightTest {
    private static final Id STYLE = Id.adapt("thrown_axe");
    private static final Vec3 START = new Vec3(0.0D, 2.0D, 0.0D);

    private static List<ThrownFlight.EventType> run(ThrownFlight flight, Collider world, Vec3 home, int ticks) {
        List<ThrownFlight.EventType> seen = new ArrayList<>();
        for (int i = 0; i < ticks && flight.phase() != ThrownFlight.Phase.DONE; i++) {
            for (ThrownFlight.Event event : flight.step(world, home)) {
                seen.add(event.type());
            }
        }
        return seen;
    }

    @Test
    void arcsDownAndSticksInTheFloor() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).build();
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.3D, 0.0D), 7);
        List<ThrownFlight.EventType> seen = run(flight, new FakeWorld(0.0D, Double.NaN), START, 100);
        assertEquals(List.of(ThrownFlight.EventType.HIT_BLOCK, ThrownFlight.EventType.LANDED), seen);
        assertEquals(ThrownFlight.Phase.STUCK, flight.phase());
        assertEquals(0.0D, flight.position().y(), 1.0E-9D);
        assertTrue(flight.position().x() > 5.0D);
        assertTrue(flight.angle() > 0.0F);
    }

    @Test
    void thrownBlockFinishesOnLanding() {
        ThrownSpec spec = ThrownSpec.builder(Id.adapt("thrown_block")).placeOnLand().build();
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(0.5D, 0.0D, 0.0D), -1);
        run(flight, new FakeWorld(0.0D, Double.NaN), null, 100);
        assertEquals(ThrownFlight.Phase.DONE, flight.phase());
    }

    @Test
    void piercesThenDeflectsOffTheLastCreature() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D).pierce(1).lifetimeTicks(12).build();
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN)
                .creature(1, new Vec3(3.0D, 2.0D, 0.0D))
                .creature(2, new Vec3(6.0D, 2.0D, 0.0D))
                .creature(3, new Vec3(9.0D, 2.0D, 0.0D));
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<ThrownFlight.EventType> seen = run(flight, world, null, 40);
        assertEquals(2, seen.stream().filter((ThrownFlight.EventType type) -> type == ThrownFlight.EventType.HIT_ENTITY).count());
        assertEquals(1, flight.pierced());
        assertTrue(flight.velocity().x() <= 0.0D);
        assertEquals(ThrownFlight.EventType.EXPIRED, seen.get(seen.size() - 1));
    }

    @Test
    void neverHitsTheThrowerOnTheWayOut() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).build();
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN).creature(7, new Vec3(0.5D, 2.0D, 0.0D));
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), 7);
        assertTrue(flight.step(world, START).isEmpty());
    }

    @Test
    void returnsOnHitAndIsCaught() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).returns(ThrownSpec.Return.ON_HIT, 0).build();
        FakeWorld world = new FakeWorld(-100.0D, 6.0D);
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<ThrownFlight.EventType> seen = run(flight, world, START, 60);
        assertEquals(List.of(ThrownFlight.EventType.HIT_BLOCK, ThrownFlight.EventType.RETURNED), seen);
        assertTrue(flight.position().distance(START) <= ThrownFlight.CATCH_DISTANCE);
    }

    @Test
    void returnFlightPassesWallsAndHurtsWhatItCrosses() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).returns(ThrownSpec.Return.AFTER_TICKS, 5).build();
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN).creature(4, new Vec3(2.5D, 2.0D, 0.0D));
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        flight.step(world, START);
        List<ThrownFlight.EventType> seen = run(flight, new FakeWorld(-100.0D, Double.NaN), START, 60);
        assertEquals(ThrownFlight.EventType.RETURNED, seen.get(seen.size() - 1));
    }

    @Test
    void stuckItemReturnsAfterItsTicks() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).returns(ThrownSpec.Return.AFTER_TICKS, 30).build();
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(0.3D, 0.0D, 0.0D), -1);
        List<ThrownFlight.EventType> seen = run(flight, new FakeWorld(0.0D, Double.NaN), START, 120);
        assertTrue(seen.contains(ThrownFlight.EventType.LANDED));
        assertEquals(ThrownFlight.EventType.RETURNED, seen.get(seen.size() - 1));
    }

    @Test
    void recallWithoutAThrowerExpires() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).returns(ThrownSpec.Return.ON_LAND, 0).build();
        ThrownFlight flight = new ThrownFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        assertTrue(flight.recall(START));
        List<ThrownFlight.EventType> seen = run(flight, new FakeWorld(0.0D, Double.NaN), null, 5);
        assertEquals(List.of(ThrownFlight.EventType.EXPIRED), seen);
    }
}
