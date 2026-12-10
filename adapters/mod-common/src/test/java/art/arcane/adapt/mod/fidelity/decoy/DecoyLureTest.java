package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.EngineBridge;
import art.arcane.adapt.api.internal.HostKey;
import art.arcane.adapt.api.internal.WorldRuntime;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.agility.TuckAndVanish;
import art.arcane.adapt.engine.adaptation.AdaptationDamageTargets;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A decoy on a mod loader lures what its ability's own rule draws on Bukkit, not every monster near it. */
class DecoyLureTest {
    private static final WorldRef WORLD = proxy(WorldRef.class, (Object self, String method, Object[] args) -> null);
    private static final Adaptation<?> SOURCE = proxy(Adaptation.class, (Object self, String method, Object[] args) -> null);
    private static HostKey host;
    private static EngineBridge bridge;

    private final PlayerRef owner = player();

    @BeforeAll
    static void startEngine() {
        WorldRuntime world = proxy(WorldRuntime.class, (Object self, String method, Object[] args) ->
            "allowsDamageTarget".equals(method) ? AdaptationDamageTargets.allows((EntityRef) args[0], (Boolean) args[1]) : null);
        bridge = proxy(EngineBridge.class, (Object self, String method, Object[] args) -> switch (method) {
            case "world" -> world;
            case "port" -> args[1];
            default -> null;
        });
        host = Engine.claimHost();
        Engine.start(host, bridge);
    }

    @AfterAll
    static void stopEngine() {
        Engine.stop(host, bridge);
    }

    @Test
    void shadowDecoyLuresIdleZombiesButNotIdlePiglinsFrogsOrUnawareWardens() {
        DecoySpec spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY)
            .lureRadius(12D, StealthShadowDecoy.lures(SOURCE, owner)).build();

        assertTrue(DecoyRuntime.lures(mob("zombie", null, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertFalse(DecoyRuntime.lures(mob("piglin", null, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertFalse(DecoyRuntime.lures(mob("frog", null, EntityTrait.ANIMAL), spec));
        assertFalse(DecoyRuntime.lures(mob("warden", null, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertTrue(DecoyRuntime.lures(mob("warden", owner, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertTrue(DecoyRuntime.lures(mob("piglin", owner, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
    }

    @Test
    void tuckAndVanishLuresOnlyTheMobsHuntingItsOwner() {
        DecoySpec spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY)
            .lureRadius(16D, (MobRef mob) -> TuckAndVanish.hunts(mob, owner)).build();

        assertTrue(DecoyRuntime.lures(mob("zombie", owner, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertFalse(DecoyRuntime.lures(mob("zombie", null, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
        assertFalse(DecoyRuntime.lures(mob("skeleton", player(), EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
    }

    @Test
    void aDecoyWithoutALureDrawsNothing() {
        DecoySpec spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DOUBLE).build();

        assertFalse(DecoyRuntime.lures(mob("zombie", owner, EntityTrait.MONSTER, EntityTrait.ENEMY), spec));
    }

    private static PlayerRef player() {
        UUID id = UUID.randomUUID();
        Loc eye = new Loc(WORLD, 0.5D, 62.6D, 0.5D);
        return proxy(PlayerRef.class, (Object self, String method, Object[] args) -> switch (method) {
            case "uuid" -> id;
            case "eyeLocation", "location" -> eye;
            default -> null;
        });
    }

    private static MobRef mob(String type, LivingRef target, EntityTrait... traits) {
        UUID id = UUID.randomUUID();
        Set<EntityTrait> has = Set.of(traits);
        Loc eye = new Loc(WORLD, 6.5D, 62.6D, 0.5D);
        return proxy(MobRef.class, (Object self, String method, Object[] args) -> switch (method) {
            case "uuid" -> id;
            case "type" -> Id.minecraft(type);
            case "target" -> target;
            case "has" -> has.contains((EntityTrait) args[0]);
            case "isValid" -> true;
            case "eyeLocation", "location" -> eye;
            default -> null;
        });
    }

    private static final Map<Class<?>, Object> PRIMITIVES = Map.of(boolean.class, false, int.class, 0, long.class, 0L,
        double.class, 0D, float.class, 0F);

    @FunctionalInterface
    private interface Answer {
        Object answer(Object self, String method, Object[] args);
    }

    private static <T> T proxy(Class<T> type, Answer answer) {
        InvocationHandler handler = (Object self, java.lang.reflect.Method method, Object[] args) -> {
            if ("equals".equals(method.getName()) && args != null && args.length == 1) {
                return self == args[0];
            }
            if ("hashCode".equals(method.getName()) && (args == null || args.length == 0)) {
                return System.identityHashCode(self);
            }
            Object value = answer.answer(self, method.getName(), args);
            return value == null && method.getReturnType().isPrimitive() ? PRIMITIVES.get(method.getReturnType()) : value;
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
