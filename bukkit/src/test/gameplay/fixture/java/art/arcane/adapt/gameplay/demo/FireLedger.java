package art.arcane.adapt.gameplay.demo;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Stands in for one player's ready-at map inside MutationEngine. The engine puts a new ready-at stamp each time an
 * ability lands with a cooldown, so counting those puts counts the fires. An ability without a cooldown leaves no stamp;
 * {@code adaptqa demo trace} gives it a 1 ms one first.
 */
final class FireLedger extends ConcurrentHashMap<String, Long> {
    private final transient LongSupplier clock;
    private final transient Map<String, Fires> fires = new ConcurrentHashMap<>();

    private FireLedger(LongSupplier clock) {
        this.clock = clock;
    }

    /** Puts a ledger in place of the player's ready-at map, keeping its running cooldowns, or returns the one there. */
    static FireLedger install(Map<UUID, Map<String, Long>> readyAt, UUID player, LongSupplier clock) {
        Map<String, Long> held = readyAt.get(player);
        if (held instanceof FireLedger ledger) {
            return ledger;
        }
        FireLedger ledger = new FireLedger(clock);
        if (held != null) {
            ledger.putAll(held);
        }
        readyAt.put(player, ledger);
        return ledger;
    }

    @Override
    public Long put(String key, Long value) {
        long tick = clock.getAsLong();
        fires.merge(key, new Fires(1, tick), (Fires before, Fires next) -> new Fires(before.count() + 1, tick));
        // The traced 1 ms would hold the ability for the rest of the tick, so it is ready from the moment it fired.
        return super.put(key, value - System.currentTimeMillis() == 1L ? value - 1L : value);
    }

    /** The engine's quit sweep drops an empty map, which would lose the counts whenever any player leaves. */
    @Override
    public boolean isEmpty() {
        return false;
    }

    Fires fires(String adaptation) {
        return fires.getOrDefault(adaptation, Fires.NONE);
    }

    int resetFires() {
        int total = 0;
        for (Fires entry : fires.values()) {
            total += entry.count();
        }
        fires.clear();
        return total;
    }

    record Fires(int count, Long lastTick) {
        static final Fires NONE = new Fires(0, null);
    }
}
