package art.arcane.adapt.mod.fidelity.world;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Redstone pulses by level and packed block position, with the tick each one ends. Written on the server thread, read anywhere. */
public final class PulseTable {
    public record Pulse(Object level, long pos, int power, long endsAt) {
    }

    private record Key(Object level, long pos) {
    }

    private final Map<Key, Pulse> pulses = new ConcurrentHashMap<>();
    private volatile boolean empty = true;

    public void put(Object level, long pos, int power, long endsAt) {
        pulses.put(new Key(level, pos), new Pulse(level, pos, Math.max(1, Math.min(15, power)), endsAt));
        empty = false;
    }

    /** The power at this block, or 0. */
    public int power(Object level, long pos) {
        if (empty) {
            return 0;
        }
        Pulse pulse = pulses.get(new Key(level, pos));
        return pulse == null ? 0 : pulse.power();
    }

    /** Removes and returns the pulses that end at or before {@code now}. */
    public List<Pulse> expire(long now) {
        List<Pulse> ended = new ArrayList<>();
        for (Iterator<Pulse> iterator = pulses.values().iterator(); iterator.hasNext(); ) {
            Pulse pulse = iterator.next();
            if (pulse.endsAt() <= now) {
                ended.add(pulse);
                iterator.remove();
            }
        }
        empty = pulses.isEmpty();
        return ended;
    }

    public boolean isEmpty() {
        return empty;
    }

    public void clear() {
        pulses.clear();
        empty = true;
    }
}
