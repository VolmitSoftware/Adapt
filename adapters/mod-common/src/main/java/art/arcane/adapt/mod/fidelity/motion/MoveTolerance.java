package art.arcane.adapt.mod.fidelity.motion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Windows after an accepted kernel act in which the move packet handler skips its "moved too quickly" check for a move
 * no longer than the act's reach. Each act opens its own window of {@link #WINDOW_TICKS}; windows never pool their
 * reach or extend each other. A window belongs to one player entity in one world, identified by identity hashes, so a
 * respawn, a rejoin or a dimension change ends it. Nowhere else is the check relaxed.
 */
public final class MoveTolerance {
    static final int WINDOW_TICKS = 10;
    private static final Map<UUID, List<Window>> WINDOWS = new ConcurrentHashMap<>();

    private MoveTolerance() {
    }

    public static void open(UUID player, int body, int world, int tick, double reach) {
        if (!(reach > 0.0D) || Double.isInfinite(reach)) {
            return;
        }
        Window opened = new Window(body, world, tick, tick + WINDOW_TICKS, reach);
        WINDOWS.compute(player, (UUID key, List<Window> held) -> {
            List<Window> live = new ArrayList<>();
            if (held != null) {
                for (Window window : held) {
                    if (window.covers(body, world, tick)) {
                        live.add(window);
                    }
                }
            }
            live.add(opened);
            return live;
        });
    }

    /** {@code distance} is the move's length from the position the player started the tick at. */
    public static boolean allows(UUID player, int body, int world, int tick, double distance) {
        boolean[] allowed = new boolean[1];
        WINDOWS.computeIfPresent(player, (UUID key, List<Window> held) -> {
            List<Window> live = new ArrayList<>();
            for (Window window : held) {
                if (window.covers(body, world, tick)) {
                    live.add(window);
                    allowed[0] |= distance <= window.reach;
                }
            }
            return live.isEmpty() ? null : live;
        });
        return allowed[0];
    }

    public static void close(UUID player) {
        WINDOWS.remove(player);
    }

    private record Window(int body, int world, int from, int until, double reach) {
        private boolean covers(int atBody, int atWorld, int tick) {
            return body == atBody && world == atWorld && tick >= from && tick <= until;
        }
    }
}
