package art.arcane.adapt.client.world;

import art.arcane.adapt.client.projectile.ProjectileClient;
import art.arcane.adapt.client.projectile.TrailBuffer;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entities the seek trail cue rides: steered arrows drawn as Heartseeker's red streak in place of their model. The cue
 * holds each one every tick; one not held for {@link #STALE_TICKS} drops out, its trail forgotten and its model back.
 */
public final class SeekTrails {
    static final int STALE_TICKS = 3;
    private static final Map<Integer, Long> HELD = new ConcurrentHashMap<>();
    private static volatile long now;

    private SeekTrails() {
    }

    /** Keeps {@code entityId} drawn as a streak for this tick. */
    public static void hold(int entityId) {
        if (entityId >= 0) {
            HELD.put(entityId, now);
        }
    }

    /** Whether {@code entityId} is drawn as its streak, with no model. */
    public static boolean hides(int entityId) {
        return !HELD.isEmpty() && HELD.containsKey(entityId);
    }

    /**
     * Moves to game tick {@code tick}, dropping entities no cue held lately or held in another world's time; the ones
     * still held.
     */
    static Set<Integer> advance(long tick) {
        now = tick;
        Iterator<Map.Entry<Integer, Long>> held = HELD.entrySet().iterator();
        while (held.hasNext()) {
            Map.Entry<Integer, Long> entry = held.next();
            long since = tick - entry.getValue();
            if (since > STALE_TICKS || since < 0L) {
                held.remove();
                ProjectileClient.forget(entry.getKey());
            }
        }
        return HELD.keySet();
    }

    /**
     * Adds the streak of {@code entityId}: its head at {@code head}, its tail along where it has been, recorded from
     * {@code last}, its position on the previous tick.
     */
    static void draw(List<double[]> lines, int entityId, Vec3 last, Vec3 head) {
        TrailBuffer trail = ProjectileClient.trail(entityId, last);
        BoltStreak.add(lines, head, trail.points());
    }
}
