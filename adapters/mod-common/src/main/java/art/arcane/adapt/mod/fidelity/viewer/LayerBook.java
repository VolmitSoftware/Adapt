package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every shown layer and the viewers holding it. Viewers who come near later, or come back, get it with the ticks it
 * has left; viewers who leave, or whom the source turns hidden from, lose it; ending a layer reaches only those who
 * hold it. Times are server ticks.
 */
final class LayerBook {
    /** A viewer near the source whose client draws layers, and whether the source is hidden from them. */
    record Viewer(UUID id, boolean hidden) {
    }

    /** One frame for one viewer. */
    record Send(UUID viewer, FxFrame frame) {
    }

    private record Key(UUID entity, Id layer) {
    }

    private static final class Entry {
        private final FxFrame.Layer frame;
        private final Set<UUID> only;
        private final long expiresAt;
        private Set<UUID> reached;

        private Entry(FxFrame.Layer frame, Set<UUID> only, long expiresAt, Set<UUID> reached) {
            this.frame = frame;
            this.only = only;
            this.expiresAt = expiresAt;
            this.reached = reached;
        }

        private boolean expired(long now) {
            return expiresAt != Long.MAX_VALUE && now >= expiresAt;
        }

        private FxFrame.Layer frameAt(long now) {
            int left = expiresAt == Long.MAX_VALUE ? 0 : (int) Math.max(1L, expiresAt - now);
            return new FxFrame.Layer(frame.entityId(), frame.layer(), frame.value(), frame.color(), frame.item(), left,
                    frame.look());
        }

        private Set<UUID> wanted(Collection<Viewer> near) {
            Set<UUID> wanted = new LinkedHashSet<>();
            for (Viewer viewer : near) {
                if (!viewer.hidden() && (only.isEmpty() || only.contains(viewer.id()))) {
                    wanted.add(viewer.id());
                }
            }
            return wanted;
        }

        private FxFrame.LayerClear clear() {
            return new FxFrame.LayerClear(frame.entityId(), frame.layer());
        }
    }

    private final Map<Key, Entry> entries = new LinkedHashMap<>();

    /**
     * Shows {@code frame} on {@code entity} to the near viewers it may reach ({@code only} empty for everyone), taking
     * it from viewers an earlier show of the same layer reached and this one does not. A layer only for viewers none
     * of whom can draw it is not kept.
     */
    synchronized List<Send> show(UUID entity, FxFrame.Layer frame, Set<UUID> only, long now, Collection<Viewer> near) {
        Key key = new Key(entity, frame.layer());
        long expiresAt = frame.durationTicks() <= 0 ? Long.MAX_VALUE : now + frame.durationTicks();
        Entry entry = new Entry(frame, Set.copyOf(only), expiresAt, Set.of());
        Set<UUID> wanted = entry.wanted(near);
        entry.reached = wanted;
        List<Send> sends = new ArrayList<>();
        for (UUID viewer : wanted) {
            sends.add(new Send(viewer, frame));
        }
        Entry previous = entries.remove(key);
        if (previous != null) {
            for (UUID viewer : previous.reached) {
                if (!wanted.contains(viewer)) {
                    sends.add(new Send(viewer, previous.clear()));
                }
            }
        }
        if (only.isEmpty() || !wanted.isEmpty()) {
            entries.put(key, entry);
        }
        return sends;
    }

    /**
     * Brings {@code entity}'s layers up to date with the viewers near it now. A source that is no longer alive ends
     * every layer for everyone holding one; expired layers are dropped, as clients expire them on their own.
     */
    synchronized List<Send> refresh(UUID entity, boolean alive, long now, Collection<Viewer> near) {
        List<Send> sends = new ArrayList<>();
        Iterator<Map.Entry<Key, Entry>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Key, Entry> next = iterator.next();
            if (!next.getKey().entity().equals(entity)) {
                continue;
            }
            Entry entry = next.getValue();
            if (!alive) {
                for (UUID viewer : entry.reached) {
                    sends.add(new Send(viewer, entry.clear()));
                }
                iterator.remove();
                continue;
            }
            if (entry.expired(now)) {
                iterator.remove();
                continue;
            }
            Set<UUID> wanted = entry.wanted(near);
            for (UUID viewer : wanted) {
                if (!entry.reached.contains(viewer)) {
                    sends.add(new Send(viewer, entry.frameAt(now)));
                }
            }
            for (UUID viewer : entry.reached) {
                if (!wanted.contains(viewer)) {
                    sends.add(new Send(viewer, entry.clear()));
                }
            }
            entry.reached = wanted;
        }
        return sends;
    }

    synchronized List<Send> hide(UUID entity, Id layer) {
        Entry entry = entries.remove(new Key(entity, layer));
        if (entry == null) {
            return List.of();
        }
        List<Send> sends = new ArrayList<>();
        for (UUID viewer : entry.reached) {
            sends.add(new Send(viewer, entry.clear()));
        }
        return sends;
    }

    synchronized List<Send> hideAll(UUID entity) {
        Map<UUID, Integer> holders = new LinkedHashMap<>();
        Iterator<Map.Entry<Key, Entry>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Key, Entry> next = iterator.next();
            if (next.getKey().entity().equals(entity)) {
                for (UUID viewer : next.getValue().reached) {
                    holders.putIfAbsent(viewer, next.getValue().frame.entityId());
                }
                iterator.remove();
            }
        }
        List<Send> sends = new ArrayList<>();
        for (Map.Entry<UUID, Integer> holder : holders.entrySet()) {
            sends.add(new Send(holder.getKey(), new FxFrame.LayerClear(holder.getValue(), null)));
        }
        return sends;
    }

    synchronized boolean showing(UUID entity, Id layer, long now) {
        Entry entry = entries.get(new Key(entity, layer));
        return entry != null && !entry.expired(now);
    }

    /** Whether any layer on {@code entity} is still kept. */
    synchronized boolean holds(UUID entity) {
        for (Key key : entries.keySet()) {
            if (key.entity().equals(entity)) {
                return true;
            }
        }
        return false;
    }
}
