package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoltFlightTest {
    private static final Vec3 START = new Vec3(0.0D, 2.0D, 0.0D);

    private static List<BoltFlight.Hit> run(BoltFlight flight, Collider world, Vec3 target, int ticks) {
        List<BoltFlight.Hit> hits = new ArrayList<>();
        for (int i = 0; i < ticks && flight.phase() == BoltFlight.Phase.FLYING; i++) {
            hits.addAll(flight.step(world, target));
        }
        return hits;
    }

    @Test
    void bouncesThenStopsOnTheLastWall() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("ricochet_bolt")).gravity(0.0D).drag(0.0D).bounces(1).build();
        FakeWorld world = new FakeWorld(-100.0D, 4.0D);
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, world, null, 20);
        assertEquals(1, hits.size());
        assertFalse(hits.get(0).last());
        assertTrue(flight.velocity().x() < 0.0D);
        assertEquals(1, flight.bounces());
    }

    @Test
    void lastBounceEndsTheFlight() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("bolt")).gravity(0.0D).build();
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, new FakeWorld(-100.0D, 4.0D), null, 20);
        assertEquals(1, hits.size());
        assertTrue(hits.get(0).last());
        assertEquals(BoltFlight.Phase.DONE, flight.phase());
        assertEquals(4.0D, flight.position().x(), 1.0E-9D);
    }

    @Test
    void homingCurvesOntoAnOffAxisTarget() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("bolt")).gravity(0.0D).drag(0.0D).build();
        Vec3 target = new Vec3(8.0D, 2.0D, 6.0D);
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN).creature(5, target);
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        flight.home(15.0D);
        List<BoltFlight.Hit> hits = run(flight, world, target, 40);
        assertEquals(1, hits.size());
        assertEquals(5, hits.get(0).contact().entityId());
        assertTrue(hits.get(0).last());
    }

    @Test
    void withoutHomingItMissesTheSameTarget() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("bolt")).gravity(0.0D).drag(0.0D).lifetimeTicks(30).build();
        Vec3 target = new Vec3(8.0D, 2.0D, 6.0D);
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        assertTrue(run(flight, new FakeWorld(-100.0D, Double.NaN).creature(5, target), null, 40).isEmpty());
        assertTrue(flight.expired());
    }

    @Test
    void piercesThroughCreaturesUntilTheLast() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("bolt")).gravity(0.0D).drag(0.0D).pierce(1).build();
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN)
                .creature(1, new Vec3(2.0D, 2.0D, 0.0D))
                .creature(2, new Vec3(5.0D, 2.0D, 0.0D));
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, world, null, 20);
        assertEquals(2, hits.size());
        assertFalse(hits.get(0).last());
        assertTrue(hits.get(1).last());
    }

    @Test
    void pinFindsTheWallBehindTheTarget() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("snare_bolt")).gravity(0.0D).drag(0.0D).pins().build();
        FakeWorld world = new FakeWorld(-100.0D, 5.0D).creature(3, new Vec3(3.5D, 2.0D, 0.0D));
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, world, null, 20);
        assertEquals(1, hits.size());
        assertNotNull(hits.get(0).pin());
        assertEquals(5.0D, hits.get(0).pin().x(), 1.0E-9D);
        assertEquals(BoltFlight.Phase.PINNED, flight.phase());
    }

    @Test
    void pinWithNoWallBehindJustHits() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("snare_bolt")).gravity(0.0D).drag(0.0D).pins().build();
        FakeWorld world = new FakeWorld(-100.0D, Double.NaN).creature(3, new Vec3(3.5D, 2.0D, 0.0D));
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, world, null, 20);
        assertNull(hits.get(0).pin());
        assertEquals(BoltFlight.Phase.DONE, flight.phase());
    }

    @Test
    void skipsOffWaterAtAShallowAngleThenDragsInIt() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("bolt")).gravity(0.0D).drag(0.0D).skipsOnWater(1).build();
        Collider water = new Collider() {
            @Override
            public Contact sweep(Vec3 from, Vec3 to, boolean entities, Set<Integer> skip) {
                return null;
            }

            @Override
            public boolean inWater(Vec3 at) {
                return at.y() < 1.0D;
            }
        };
        BoltFlight flight = new BoltFlight(spec, new Vec3(0.0D, 1.1D, 0.0D), new Vec3(1.0D, -0.2D, 0.0D), -1);
        flight.step(water, null);
        assertEquals(1, flight.skips());
        assertTrue(flight.velocity().y() > 0.0D);

        BoltFlight steep = new BoltFlight(spec, new Vec3(0.0D, 1.1D, 0.0D), new Vec3(0.2D, -1.0D, 0.0D), -1);
        steep.step(water, null);
        assertEquals(0, steep.skips());
        double before = steep.velocity().length();
        steep.step(water, null);
        assertTrue(steep.velocity().length() < before);
    }

    @Test
    void bounceFilterStopsOnBlocksItRejects() {
        BoltSpec spec = BoltSpec.builder(Id.adapt("ricochet_bolt")).gravity(0.0D).drag(0.0D).bounces(2)
                .bounceOn((BlockRef block) -> false).build();
        BoltFlight flight = new BoltFlight(spec, START, new Vec3(1.0D, 0.0D, 0.0D), -1);
        List<BoltFlight.Hit> hits = run(flight, new FakeWorld(-100.0D, 4.0D), null, 20);
        assertEquals(1, hits.size());
        assertTrue(hits.get(0).last());
    }
}
