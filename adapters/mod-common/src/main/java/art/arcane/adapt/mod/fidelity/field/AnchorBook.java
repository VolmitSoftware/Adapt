package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anchors by channel and key, with lifetimes and channel removals. A persistent anchor that comes back with its chunk
 * after its channel was removed is refused through {@link #admits}.
 */
public final class AnchorBook<A> {
    private final Map<Id, Map<String, Entry<A>>> channels = new ConcurrentHashMap<>();
    private final Map<Id, Long> removedAt = new ConcurrentHashMap<>();
    private final Map<Id, Map<String, Long>> keysRemovedAt = new ConcurrentHashMap<>();

    private record Entry<A>(A anchor, long placedAt, long expiresAt) {
    }

    /** Files the anchor under channel and key; returns the anchor it replaced, or null. */
    public A put(Id channel, String key, A anchor, long now, int lifetimeTicks) {
        long expires = lifetimeTicks > 0 ? now + lifetimeTicks : Long.MAX_VALUE;
        Map<String, Long> removedKeys = keysRemovedAt.get(channel);
        if (removedKeys != null) {
            removedKeys.remove(key);
        }
        removedAt.computeIfPresent(channel, (Id ignored, Long removed) -> removed >= now ? now - 1L : removed);
        Entry<A> previous = channels.computeIfAbsent(channel, (Id ignored) -> new ConcurrentHashMap<>())
            .put(key, new Entry<>(anchor, now, expires));
        return previous == null ? null : previous.anchor;
    }

    public A get(Id channel, String key) {
        Map<String, Entry<A>> keys = channels.get(channel);
        Entry<A> entry = keys == null ? null : keys.get(key);
        return entry == null ? null : entry.anchor;
    }

    /** Removes the entry only while it still holds this anchor, and refuses older anchors under the key later. */
    public boolean remove(Id channel, String key, A anchor, long now) {
        Map<String, Entry<A>> keys = channels.get(channel);
        if (keys == null) {
            return false;
        }
        Entry<A> entry = keys.get(key);
        if (entry == null || entry.anchor != anchor) {
            return false;
        }
        keys.remove(key, entry);
        keysRemovedAt.computeIfAbsent(channel, (Id ignored) -> new ConcurrentHashMap<>()).put(key, now);
        if (keys.isEmpty()) {
            channels.remove(channel, keys);
        }
        return true;
    }

    /** Empties the channel and remembers when, so anchors placed before then are refused later. */
    public List<A> removeAll(Id channel, long now) {
        removedAt.put(channel, now);
        keysRemovedAt.remove(channel);
        Map<String, Entry<A>> keys = channels.remove(channel);
        List<A> removed = new ArrayList<>();
        if (keys != null) {
            for (Entry<A> entry : keys.values()) {
                removed.add(entry.anchor);
            }
        }
        return removed;
    }

    /** Whether an anchor placed at {@code placedAt} may still exist under channel and key. */
    public boolean admits(Id channel, String key, long placedAt) {
        Long removed = removedAt.get(channel);
        if (removed != null && placedAt <= removed) {
            return false;
        }
        Map<String, Long> keys = keysRemovedAt.get(channel);
        Long keyRemoved = keys == null ? null : keys.get(key);
        return keyRemoved == null || placedAt > keyRemoved;
    }

    /** Removes and returns the anchors whose lifetime ended by {@code now}. */
    public List<A> expire(long now) {
        List<A> expired = new ArrayList<>();
        for (Map.Entry<Id, Map<String, Entry<A>>> channel : channels.entrySet()) {
            for (Map.Entry<String, Entry<A>> key : new ArrayList<>(channel.getValue().entrySet())) {
                if (key.getValue().expiresAt <= now && channel.getValue().remove(key.getKey(), key.getValue())) {
                    expired.add(key.getValue().anchor);
                }
            }
            if (channel.getValue().isEmpty()) {
                channels.remove(channel.getKey(), channel.getValue());
            }
        }
        return expired;
    }

    public int size() {
        int size = 0;
        for (Map<String, Entry<A>> keys : channels.values()) {
            size += keys.size();
        }
        return size;
    }

    public boolean isEmpty() {
        return channels.isEmpty();
    }

    public List<A> all() {
        List<A> all = new ArrayList<>();
        for (Map<String, Entry<A>> keys : channels.values()) {
            for (Entry<A> entry : keys.values()) {
                all.add(entry.anchor);
            }
        }
        return all;
    }

    public void clear() {
        channels.clear();
        removedAt.clear();
        keysRemovedAt.clear();
    }
}
