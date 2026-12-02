package art.arcane.adapt.mod.fidelity.world;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Entities that pass through blocks for a few ticks after a blink, one table per side. */
public final class PhaseTable {
    public static final PhaseTable SERVER = new PhaseTable();
    public static final PhaseTable CLIENT = new PhaseTable();
    static final long NANOS_PER_TICK = 50_000_000L;

    private final Map<UUID, Long> until = new ConcurrentHashMap<>();

    PhaseTable() {
    }

    public void open(UUID entity, int ticks) {
        open(entity, ticks, System.nanoTime());
    }

    void open(UUID entity, int ticks, long now) {
        if (entity != null && ticks > 0) {
            until.merge(entity, now + (ticks * NANOS_PER_TICK), Math::max);
        }
    }

    public boolean phasing(UUID entity) {
        return phasing(entity, System.nanoTime());
    }

    boolean phasing(UUID entity, long now) {
        Long end = entity == null ? null : until.get(entity);
        if (end == null) {
            return false;
        }
        if (now - end > 0L) {
            until.remove(entity, end);
            return false;
        }
        return true;
    }

    public boolean isEmpty() {
        return until.isEmpty();
    }

    public void clear() {
        until.clear();
    }
}
