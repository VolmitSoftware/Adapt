package art.arcane.adapt.mod.fidelity.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Tick scale accounting per target. Each natural tick of a target asks {@link #advance} how many ticks to run: 0 skips
 * it, 1 is normal, more accelerates. Over n natural ticks a factor f runs floor(n * f) ticks.
 */
public final class TickScaleLedger<K> {
    private static final int FOREVER = Integer.MAX_VALUE;

    private final double cap;
    private final Map<K, Entry> entries = new ConcurrentHashMap<>();

    public TickScaleLedger(double cap) {
        this.cap = Math.max(1.0D, cap);
    }

    public double cap() {
        return cap;
    }

    /** Clamps the factor to [0, cap]. Ticks of 0 or less run until cleared. Returns the factor kept. */
    public double set(K key, double factor, int ticks) {
        double kept = clamp(factor);
        if (kept == 1.0D) {
            entries.remove(key);
            return kept;
        }
        Entry previous = entries.get(key);
        double carry = previous == null ? 0.0D : Math.min(previous.carry, 1.0D);
        entries.put(key, new Entry(kept, ticks <= 0 ? FOREVER : ticks, carry));
        return kept;
    }

    public double clamp(double factor) {
        if (Double.isNaN(factor) || factor <= 0.0D) {
            return 0.0D;
        }
        return Math.min(factor, cap);
    }

    public double factor(K key) {
        Entry entry = entries.get(key);
        return entry == null ? 1.0D : entry.factor;
    }

    /** Ticks left, or 0 when the target is not scaled. */
    public int remaining(K key) {
        Entry entry = entries.get(key);
        return entry == null ? 0 : entry.remaining;
    }

    public boolean scaled(K key) {
        return entries.containsKey(key);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    public void clear(K key) {
        entries.remove(key);
    }

    public void clear() {
        entries.clear();
    }

    public List<K> keys() {
        return new ArrayList<>(entries.keySet());
    }

    /** Ticks to run for this natural tick of the target; 1 when it is not scaled. */
    public int advance(K key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return 1;
        }
        entry.carry += entry.factor;
        int runs = (int) Math.floor(entry.carry + 1.0E-9D);
        entry.carry -= runs;
        if (entry.remaining != FOREVER && --entry.remaining <= 0) {
            entries.remove(key, entry);
        }
        return runs;
    }

    /** Drops the targets that are gone; returns them. */
    public List<K> sweep(Predicate<K> gone) {
        List<K> removed = new ArrayList<>();
        for (K key : keys()) {
            if (gone.test(key)) {
                entries.remove(key);
                removed.add(key);
            }
        }
        return removed;
    }

    private static final class Entry {
        private final double factor;
        private int remaining;
        private double carry;

        private Entry(double factor, int remaining, double carry) {
            this.factor = factor;
            this.remaining = remaining;
            this.carry = carry;
        }
    }
}
