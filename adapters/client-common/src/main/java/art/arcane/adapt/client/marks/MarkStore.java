package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The marks one client draws, by channel and key, each expiring at its own time. */
final class MarkStore {
    static final int LIMIT = 8192;
    private static final long MILLIS_PER_TICK = 50L;

    private final Map<MarkKey, ClientMark> marks = new LinkedHashMap<>();

    synchronized void apply(FxFrame.Mark frame, long nowMillis) {
        MarkKey key = new MarkKey(frame.channel(), frame.key());
        long expires = frame.durationTicks() <= 0 ? Long.MAX_VALUE : nowMillis + (frame.durationTicks() * MILLIS_PER_TICK);
        marks.remove(key);
        marks.put(key, new ClientMark(frame, expires));
        if (marks.size() > LIMIT) {
            Iterator<MarkKey> oldest = marks.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    synchronized void clear(String channel, String key) {
        if (key == null || key.isEmpty()) {
            marks.keySet().removeIf((MarkKey entry) -> entry.channel().equals(channel));
            return;
        }
        marks.remove(new MarkKey(channel, key));
    }

    synchronized void clearAll() {
        marks.clear();
    }

    /** The marks still showing at {@code nowMillis}; expired ones are dropped. */
    synchronized List<ClientMark> visible(long nowMillis) {
        marks.values().removeIf((ClientMark mark) -> mark.expiresAt() <= nowMillis);
        return List.copyOf(new ArrayList<>(marks.values()));
    }

    /** The RGB colour of a live entity mark on {@code entityId}, or {@code fallback}. */
    synchronized int outline(int entityId, long nowMillis, int fallback) {
        for (ClientMark mark : marks.values()) {
            FxFrame.Mark frame = mark.frame();
            if (frame.entityId() == entityId && mark.kind() == FxFrame.Mark.Kind.ENTITY
                    && mark.expiresAt() > nowMillis) {
                return frame.color() & 0xFFFFFF;
            }
        }
        return fallback;
    }

    synchronized int size() {
        return marks.size();
    }

    private record MarkKey(String channel, String key) {
    }
}
