package art.arcane.adapt.mod.feature.menu;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The open prompt of each viewer, by token. A new prompt cancels the one it replaces; each prompt then gets exactly
 * one of its answer or its cancel, unless the viewer quits.
 */
final class PromptLedger<V> {
    private final Map<UUID, Pending<V>> pending = new ConcurrentHashMap<>();
    private final AtomicInteger tokens = new AtomicInteger();

    private record Pending<V>(int token, Consumer<V> answer, Runnable cancelled) {
    }

    /** Opens a prompt for {@code viewer} and returns its token. */
    int open(UUID viewer, Consumer<V> answer, Runnable cancelled) {
        int token = tokens.incrementAndGet();
        Pending<V> previous = pending.put(viewer, new Pending<>(token, answer, cancelled));
        if (previous != null) {
            previous.cancelled().run();
        }
        return token;
    }

    /** Answers prompt {@code token} of {@code viewer}, or cancels it; false when that prompt is not open. */
    boolean answer(UUID viewer, int token, boolean cancel, V values) {
        Pending<V> current = pending.get(viewer);
        if (current == null || current.token() != token || !pending.remove(viewer, current)) {
            return false;
        }
        if (cancel) {
            current.cancelled().run();
        } else {
            current.answer().accept(values);
        }
        return true;
    }

    /** Drops the viewer's prompt without running either callback. */
    void forget(UUID viewer) {
        pending.remove(viewer);
    }
}
