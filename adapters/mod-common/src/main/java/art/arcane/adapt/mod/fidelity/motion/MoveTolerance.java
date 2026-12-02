package art.arcane.adapt.mod.fidelity.motion;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Windows after an accepted kernel tick in which the move packet handler skips its "moved too quickly" check for that
 * player. Nowhere else is the check relaxed.
 */
public final class MoveTolerance {
    static final long WINDOW_NANOS = 1_000_000_000L;
    private static final Map<UUID, Long> UNTIL = new ConcurrentHashMap<>();

    private MoveTolerance() {
    }

    public static void open(UUID player) {
        open(player, System.nanoTime());
    }

    static void open(UUID player, long now) {
        UNTIL.merge(player, now + WINDOW_NANOS, Math::max);
    }

    public static boolean allows(UUID player) {
        return allows(player, System.nanoTime());
    }

    static boolean allows(UUID player, long now) {
        Long until = UNTIL.get(player);
        if (until == null) {
            return false;
        }
        if (now - until > 0L) {
            UNTIL.remove(player, until);
            return false;
        }
        return true;
    }

    public static void close(UUID player) {
        UNTIL.remove(player);
    }
}
