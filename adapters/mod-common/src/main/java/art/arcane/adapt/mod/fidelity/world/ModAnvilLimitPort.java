package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Lift hooks read by the anvil's "Too Expensive!" check and its result hook. */
public final class ModAnvilLimitPort implements AnvilLimitPort {
    private static final List<LiftHook> HOOKS = new CopyOnWriteArrayList<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Subscription onLift(LiftHook hook) {
        if (hook == null) {
            return Subscription.NONE;
        }
        HOOKS.add(hook);
        return () -> HOOKS.remove(hook);
    }

    public static boolean idle() {
        return HOOKS.isEmpty();
    }

    public static boolean lifts(PlayerRef player) {
        for (LiftHook hook : HOOKS) {
            if (hook.lifts(player)) {
                return true;
            }
        }
        return false;
    }
}
