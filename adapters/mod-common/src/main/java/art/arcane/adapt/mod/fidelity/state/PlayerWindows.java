package art.arcane.adapt.mod.fidelity.state;

import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Timed per-player windows such as a swing speed or a use-time factor, one table per side so an integrated server and
 * its client never read each other's. Times are the player's own tick count; a window that starts after now (the
 * player respawned) is over.
 */
public final class PlayerWindows {
    public static final PlayerWindows SERVER = new PlayerWindows();
    public static final PlayerWindows CLIENT = new PlayerWindows();

    private final Map<UUID, Map<Id, Window>> windows = new ConcurrentHashMap<>();

    /** One window: a factor, an optional item filter, its start tick and length, and a running use-time remainder. */
    public static final class Window {
        private final double factor;
        private final Id item;
        private final int start;
        private final int ticks;
        private double carry;

        Window(double factor, Id item, int start, int ticks) {
            this.factor = factor;
            this.item = item;
            this.start = start;
            this.ticks = ticks;
        }

        public double factor() {
            return factor;
        }

        public Id item() {
            return item;
        }

        public boolean open(int now) {
            return now >= start && now < start + ticks;
        }

        public boolean appliesTo(Id used) {
            return item == null || item.equals(used);
        }

        /**
         * Extra countdown steps this tick for a use running {@code factor} times as fast: positive to skip ticks,
         * negative to hold a tick back.
         */
        public int extraSteps() {
            carry += factor - 1.0D;
            int whole = (int) carry;
            carry -= whole;
            return whole;
        }
    }

    public static PlayerWindows side(boolean client) {
        return client ? CLIENT : SERVER;
    }

    /** Opens {@code kind} for {@code ticks} from {@code now}, replacing any open one; 0 ticks closes it. */
    public void open(UUID player, Id kind, double factor, Id item, int now, int ticks) {
        if (ticks <= 0) {
            close(player, kind);
            return;
        }
        windows.computeIfAbsent(player, (UUID added) -> new ConcurrentHashMap<>())
            .put(kind, new Window(factor, item, now, ticks));
    }

    /** Closes {@code kind} and every window whose kind path extends it, such as each item's use time. */
    public void closeAll(UUID player, Id kind) {
        Map<Id, Window> owned = windows.get(player);
        if (owned != null) {
            owned.keySet().removeIf((Id open) -> open.namespace().equals(kind.namespace())
                && open.path().startsWith(kind.path()));
        }
    }

    public void close(UUID player, Id kind) {
        Map<Id, Window> owned = windows.get(player);
        if (owned != null) {
            owned.remove(kind);
        }
    }

    public void clear(UUID player) {
        windows.remove(player);
    }

    public void clearAll() {
        windows.clear();
    }

    /** The open window of {@code kind}, or null; a closed one is dropped. */
    public Window get(UUID player, Id kind, int now) {
        Map<Id, Window> owned = windows.get(player);
        Window window = owned == null ? null : owned.get(kind);
        if (window == null) {
            return null;
        }
        if (!window.open(now)) {
            owned.remove(kind, window);
            return null;
        }
        return window;
    }

    public boolean active(UUID player, Id kind, int now) {
        return get(player, kind, now) != null;
    }

    /** The factor of the open window of {@code kind}, or 1. */
    public double factor(UUID player, Id kind, int now) {
        Window window = get(player, kind, now);
        return window == null ? 1.0D : window.factor();
    }
}
