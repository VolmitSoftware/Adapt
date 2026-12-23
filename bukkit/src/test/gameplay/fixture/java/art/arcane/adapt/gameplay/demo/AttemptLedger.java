package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.api.internal.EngineBridge;
import art.arcane.adapt.api.internal.MutationRuntime;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts how a pair ability's tries end, so a take that saw no effect can tell an ability whose trigger never came from
 * one the engine refused (cooldown, level) and one that ran and found nothing to do.
 */
final class AttemptLedger {
    private static final String LINE = "ADAPT_QA DEMO ATTEMPTS %s refused=%d missed=%d landed=%d";
    private final Map<UUID, Map<String, Tries>> tries = new ConcurrentHashMap<>();

    /** Puts the counter between the abilities and the running engine, once per engine. */
    void install(EngineBridge bridge) {
        try {
            Field services = bridge.getClass().getDeclaredField("services");
            services.setAccessible(true);
            Object held = services.get(bridge);
            Field mutations = held.getClass().getDeclaredField("mutations");
            mutations.setAccessible(true);
            MutationRuntime engine = (MutationRuntime) mutations.get(held);
            if (!Proxy.isProxyClass(engine.getClass())) {
                mutations.set(held, around(engine));
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("The mutation engine cannot be watched", failure);
        }
    }

    MutationRuntime around(MutationRuntime engine) {
        return (MutationRuntime) Proxy.newProxyInstance(MutationRuntime.class.getClassLoader(), new Class<?>[]{MutationRuntime.class},
                (Object proxy, Method method, Object[] arguments) -> {
                    boolean counts = method.getName().equals("fire") || method.getName().equals("quote");
                    boolean ready = counts && engine.ready((Signature<?>) arguments[0], (PlayerRef) arguments[1]);
                    Object result;
                    try {
                        result = method.invoke(engine, arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                    if (counts) {
                        count((Signature<?>) arguments[0], (PlayerRef) arguments[1], ready, (Boolean) result);
                    }
                    return result;
                });
    }

    private void count(Signature<?> signature, PlayerRef player, boolean ready, boolean landed) {
        String id = MutationAdaptation.id(signature.getSlot().pair(), signature.getSlot().ability()).toString();
        Tries one = new Tries(ready || landed ? 0 : 1, ready && !landed ? 1 : 0, landed ? 1 : 0);
        tries.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).merge(id, one, Tries::plus);
    }

    String line(UUID player, String id) {
        Tries held = tries.getOrDefault(player, Map.of()).getOrDefault(id, Tries.NONE);
        return String.format(Locale.ROOT, LINE, id, held.refused(), held.missed(), held.landed());
    }

    void reset(UUID player) {
        tries.remove(player);
    }

    private record Tries(int refused, int missed, int landed) {
        private static final Tries NONE = new Tries(0, 0, 0);

        private Tries plus(Tries other) {
            return new Tries(refused + other.refused, missed + other.missed, landed + other.landed);
        }
    }
}
