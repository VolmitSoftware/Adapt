package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModThrownTest {
    private static final Id STYLE = Id.adapt("thrown_item");
    private static final Id BLOCK_STYLE = Id.adapt("thrown_block");
    private static final WorldRef WORLD = stub(WorldRef.class, (Object proxy, Method method, Object[] args) ->
            identity(proxy, method, args));
    private static final ItemRef TRIDENT = stub(ItemRef.class, (Object proxy, Method method, Object[] args) ->
            identity(proxy, method, args));

    @Test
    void anExpiredFlightDropsTheItemItKeeps() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D).lifetimeTicks(5).keeps(TRIDENT).build();
        Body body = new Body();
        ModThrown thrown = flight(body, spec, new Thrower(new Vec3(0.0D, 0.0D, 0.0D)), new Vec3(1.0D, 0.0D, 0.0D));

        tickOut(thrown);

        assertNotNull(body.landedAt);
        assertEquals(5.0D, body.landedAt.x(), 1.0E-9D);
    }

    @Test
    void aReturnFlightCutShortByTheThrowerLeavingDropsTheItemItKeeps() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D)
                .returns(ThrownSpec.Return.AFTER_TICKS, 0).keeps(TRIDENT).build();
        Body body = new Body();
        Thrower thrower = new Thrower(new Vec3(30.0D, 0.0D, 0.0D));
        ModThrown thrown = flight(body, spec, thrower, new Vec3(1.0D, 0.0D, 0.0D));
        thrown.tick();
        thrower.dead = true;

        tickOut(thrown);

        assertNotNull(body.landedAt);
    }

    @Test
    void stoppingTheServerMidFlightDropsTheItemItKeeps() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D).keeps(TRIDENT).build();
        Body body = new Body();
        ModThrown thrown = flight(body, spec, new Thrower(new Vec3(30.0D, 0.0D, 0.0D)), new Vec3(1.0D, 0.0D, 0.0D));
        thrown.tick();

        thrown.discard();

        assertNotNull(body.landedAt);
    }

    @Test
    void aFlightItsOwnerRemovesDropsNothing() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D).keeps(TRIDENT).build();
        Body body = new Body();
        ModThrown thrown = flight(body, spec, new Thrower(new Vec3(30.0D, 0.0D, 0.0D)), new Vec3(1.0D, 0.0D, 0.0D));
        thrown.tick();

        thrown.remove();

        assertNull(body.landedAt);
        assertTrue(body.discarded);
    }

    @Test
    void aVisualFlightThatExpiresIsOnlyDiscarded() {
        ThrownSpec spec = ThrownSpec.builder(STYLE).gravity(0.0D).drag(0.0D).lifetimeTicks(5).build();
        Body body = new Body();
        ModThrown thrown = flight(body, spec, new Thrower(new Vec3(0.0D, 0.0D, 0.0D)), new Vec3(1.0D, 0.0D, 0.0D));

        tickOut(thrown);

        assertNull(body.landedAt);
        assertTrue(body.discarded);
    }

    @Test
    void aVisualBlockFlightThatExpiresIsOnlyDiscarded() {
        ThrownSpec spec = ThrownSpec.builder(BLOCK_STYLE).gravity(0.0D).drag(0.0D).lifetimeTicks(5).build();
        Body body = new Body(-100.0D);
        ModThrown thrown = blockFlight(body, spec, new Vec3(1.0D, 0.0D, 0.0D));

        tickOut(thrown);

        assertNull(body.landedAt);
        assertTrue(body.discarded);
    }

    @Test
    void aVisualBlockFlightThatLandsIsOnlyDiscarded() {
        ThrownSpec spec = ThrownSpec.builder(BLOCK_STYLE).gravity(0.0D).drag(0.0D).lifetimeTicks(60).build();
        Body body = new Body(-2.0D);
        ModThrown thrown = blockFlight(body, spec, new Vec3(1.0D, -0.5D, 0.0D));

        tickOut(thrown);

        assertNull(body.landedAt);
        assertTrue(body.discarded);
    }

    @Test
    void aBlockFlightThatKeepsItsItemLandsToDropIt() {
        ThrownSpec spec = ThrownSpec.builder(BLOCK_STYLE).gravity(0.0D).drag(0.0D).lifetimeTicks(60).keeps(TRIDENT).build();
        Body body = new Body(-2.0D);
        ModThrown thrown = blockFlight(body, spec, new Vec3(1.0D, -0.5D, 0.0D));

        tickOut(thrown);

        assertNotNull(body.landedAt);
    }

    @Test
    void aRecalledItemFliesIntoTheThrowersHandsWithANeverReturnSpec() {
        AtomicInteger caught = new AtomicInteger();
        ThrownSpec spec = ThrownSpec.builder(STYLE).spin(-30.0D).gravity(0.0D).drag(0.0D).lifetimeTicks(60)
                .onReturn((Thrown done) -> caught.incrementAndGet()).build();
        Body body = new Body();
        Thrower thrower = new Thrower(new Vec3(10.0D, 0.0D, 0.0D));
        ModThrown thrown = flight(body, spec, thrower, new Vec3(1.2D, 0.25D, 0.0D));

        assertTrue(thrown.returnHome());
        tickOut(thrown);

        assertEquals(1, caught.get());
        assertNull(body.landedAt);
    }

    private static ModThrown flight(Body body, ThrownSpec spec, Thrower thrower, Vec3 velocity) {
        ThrownFlight flight = new ThrownFlight(spec, Vec3.ZERO, velocity, thrower.id);
        body.position = Vec3.ZERO;
        return new ModThrown(body, flight, spec, thrower.ref, false);
    }

    private static ModThrown blockFlight(Body body, ThrownSpec spec, Vec3 velocity) {
        Thrower thrower = new Thrower(new Vec3(-30.0D, 0.0D, 0.0D));
        ThrownFlight flight = new ThrownFlight(spec, Vec3.ZERO, velocity, thrower.id);
        body.position = Vec3.ZERO;
        return new ModThrown(body, flight, spec, thrower.ref, true);
    }

    private static void tickOut(ModThrown thrown) {
        for (int tick = 0; tick < 400; tick++) {
            if (!thrown.tick()) {
                return;
            }
        }
        throw new AssertionError("flight never ended");
    }

    private static final class Thrower {
        private final int id = 7;
        private final Vec3 at;
        private boolean dead;
        private final EntityRef ref;

        private Thrower(Vec3 at) {
            this.at = at;
            this.ref = stub(EntityRef.class, (Object proxy, Method method, Object[] args) -> switch (method.getName()) {
                case "isValid" -> true;
                case "isDead" -> dead;
                case "world" -> WORLD;
                case "location" -> new Loc(WORLD, this.at.x(), this.at.y(), this.at.z());
                case "height" -> 0.0D;
                case "entityId" -> id;
                default -> identity(proxy, method, args);
            });
        }
    }

    private static final class Body implements FlightBody {
        private final double ground;
        private Vec3 position;
        private @Nullable Vec3 landedAt;
        private boolean discarded;
        private final EntityRef ref = stub(EntityRef.class, (Object proxy, Method method, Object[] args) ->
                switch (method.getName()) {
                    case "isValid" -> !discarded;
                    case "world" -> WORLD;
                    default -> identity(proxy, method, args);
                });

        private Body() {
            this(-100.0D);
        }

        private Body(double ground) {
            this.ground = ground;
        }

        @Override
        public EntityRef entity() {
            return ref;
        }

        @Override
        public Collider collider() {
            return new FakeWorld(ground, Double.NaN);
        }

        @Override
        public @Nullable EntityRef entity(int entityId) {
            return null;
        }

        @Override
        public void place(Vec3 position, Vec3 velocity, float spin) {
            this.position = position;
        }

        @Override
        public void land(Vec3 at, boolean place) {
            assertFalse(place);
            landedAt = at;
            discarded = true;
        }

        @Override
        public void pin(EntityRef target, Vec3 at) {
        }

        @Override
        public void discard() {
            discarded = true;
        }
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static Object identity(Object proxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> method.getDeclaringClass().getSimpleName();
            default -> fallback(method);
        };
    }

    private static @Nullable Object fallback(Method method) {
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
}
