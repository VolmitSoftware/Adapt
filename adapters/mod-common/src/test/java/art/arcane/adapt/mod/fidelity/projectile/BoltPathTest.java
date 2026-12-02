package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoltPathTest {
    private static final double SPEED_UP = 1.25D;

    @Test
    void thePreviewTracesTheRicochetTheBoltFlies() {
        FakeWorld world = new FakeWorld(0.0D, 6.0D);
        Vec3 start = new Vec3(0.0D, 2.0D, 0.0D);
        Vec3 launch = new Vec3(1.2D, 0.1D, 0.3D);
        BoltSpec.Builder spec = BoltSpec.builder(Id.adapt("ricochet_bolt")).bounces(2);

        BoltPath.Path predicted = BoltPath.trace(spec.build(), start, launch, world, SPEED_UP, 200);

        List<Vec3> flown = new ArrayList<>();
        List<BoltHit> hits = new ArrayList<>();
        BoltSpec flying = spec.onHit((BoltHit hit) -> {
            hits.add(hit);
            if (hit.block() != null && !hit.last()) {
                hit.bolt().steer(hit.velocity().multiply(SPEED_UP));
            }
        }).build();
        ModBolt bolt = new ModBolt(new Body(world, flown), new BoltFlight(flying, start, launch, -1), flying, null);
        for (int tick = 0; tick < 200 && bolt.tick(); tick++) {
            assertTrue(tick < 199);
        }

        assertTrue(predicted.marks().stream().anyMatch((BoltPath.Mark mark) -> mark.kind() == BoltPath.Kind.BOUNCE));
        assertEquals(hits.size(), predicted.marks().size());
        for (int index = 0; index < hits.size(); index++) {
            assertEquals(0.0D, hits.get(index).at().position().distance(predicted.marks().get(index).at()), 1.0E-9D);
        }
        assertEquals(flown.size(), predicted.points().size() - 1);
        for (int index = 0; index < flown.size(); index++) {
            assertEquals(0.0D, flown.get(index).distance(predicted.points().get(index + 1)), 1.0E-9D);
        }
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static Object fallback(Method method) {
        Class<?> type = method.getReturnType();
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == double.class) {
            return 0.0D;
        }
        if (type == float.class) {
            return 0.0F;
        }
        if (type == long.class) {
            return 0L;
        }
        return null;
    }

    /** A bolt body that records where the flight places it each tick. */
    private static final class Body implements FlightBody {
        private final Collider world;
        private final List<Vec3> placed;
        private final EntityRef entity;

        private Body(Collider world, List<Vec3> placed) {
            this.world = world;
            this.placed = placed;
            BlockRef block = stub(BlockRef.class, (Object proxy, Method method, Object[] args) -> fallback(method));
            WorldRef level = stub(WorldRef.class, (Object proxy, Method method, Object[] args) ->
                method.getName().equals("blockAt") ? block : fallback(method));
            this.entity = stub(EntityRef.class, (Object proxy, Method method, Object[] args) -> switch (method.getName()) {
                case "isValid" -> true;
                case "world" -> level;
                default -> fallback(method);
            });
        }

        @Override
        public EntityRef entity() {
            return entity;
        }

        @Override
        public Collider collider() {
            return world;
        }

        @Override
        public EntityRef entity(int entityId) {
            return null;
        }

        @Override
        public void place(Vec3 position, Vec3 velocity, float spin) {
            placed.add(position);
        }

        @Override
        public void land(Vec3 at, boolean place) {
        }

        @Override
        public void pin(EntityRef target, Vec3 at) {
        }

        @Override
        public void discard() {
        }
    }
}
