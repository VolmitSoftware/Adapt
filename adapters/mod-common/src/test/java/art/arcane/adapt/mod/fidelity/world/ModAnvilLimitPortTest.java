package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModAnvilLimitPortTest {
    private final ModAnvilLimitPort port = new ModAnvilLimitPort();
    private final List<Subscription> hooks = new ArrayList<>();

    @AfterEach
    void stop() {
        hooks.forEach(Subscription::cancel);
    }

    @Test
    void withoutHooksThePortIsIdleAndLiftsNobody() {
        assertTrue(ModAnvilLimitPort.idle());
        assertFalse(ModAnvilLimitPort.lifts(player()));
    }

    @Test
    void anyHookThatLiftsThePlayerLiftsTheAnvil() {
        PlayerRef smith = player();
        PlayerRef other = player();
        hooks.add(port.onLift((PlayerRef player) -> false));
        hooks.add(port.onLift((PlayerRef player) -> player == smith));

        assertFalse(ModAnvilLimitPort.idle());
        assertTrue(ModAnvilLimitPort.lifts(smith));
        assertFalse(ModAnvilLimitPort.lifts(other));
    }

    @Test
    void aCancelledHookNoLongerLifts() {
        PlayerRef smith = player();
        Subscription hook = port.onLift((PlayerRef player) -> true);

        hook.cancel();

        assertTrue(ModAnvilLimitPort.idle());
        assertFalse(ModAnvilLimitPort.lifts(smith));
    }

    private static PlayerRef player() {
        return (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[]{PlayerRef.class},
            (Object proxy, Method method, Object[] args) -> null);
    }
}
