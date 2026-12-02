package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entities that pass through blocks for a few ticks after a blink, one table per side. A window opened while sinking
 * also passes the floors whose tops lie above its floor height, so a descent can drop through the block it stood on.
 */
public final class PhaseTable {
    public static final PhaseTable SERVER = new PhaseTable();
    public static final PhaseTable CLIENT = new PhaseTable();
    public static final double NO_FLOOR = Double.POSITIVE_INFINITY;
    static final long NANOS_PER_TICK = 50_000_000L;
    private static final double FLOOR_SLACK = 1.0E-5D;

    private record Window(long until, double floor) {
    }

    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

    PhaseTable() {
    }

    /** Opens {@code ticks} of phasing; {@code floor} is the lowest height a sinking body may reach, or {@link #NO_FLOOR}. */
    public void open(UUID entity, int ticks, double floor) {
        open(entity, ticks, floor, System.nanoTime());
    }

    void open(UUID entity, int ticks, double floor, long now) {
        if (entity != null && ticks > 0) {
            long until = now + (ticks * NANOS_PER_TICK);
            windows.merge(entity, new Window(until, floor),
                (Window held, Window added) -> new Window(Math.max(held.until(), added.until()), added.floor()));
        }
    }

    public boolean phasing(UUID entity) {
        return phasing(entity, System.nanoTime());
    }

    boolean phasing(UUID entity, long now) {
        Window window = entity == null ? null : windows.get(entity);
        if (window == null) {
            return false;
        }
        if (now - window.until() > 0L) {
            windows.remove(entity, window);
            return false;
        }
        return true;
    }

    /** The floor height of the entity's open window, or {@link #NO_FLOOR}. */
    public double floor(UUID entity) {
        Window window = entity == null ? null : windows.get(entity);
        return window == null ? NO_FLOOR : window.floor();
    }

    /** The lowest height a body at {@code y} may sink to on the phasing move of {@code result}, or {@link #NO_FLOOR}. */
    public static double sinkFloor(double y, MotionResult result) {
        Vec3 velocity = result.velocity();
        return result.sinks() && velocity != null && velocity.y() < 0.0D ? y + velocity.y() : NO_FLOOR;
    }

    /** Whether a block top at {@code top} under a sinking body lies above its {@code floor}, so the body passes it. */
    public static boolean sinksThrough(double top, double floor) {
        return top > floor + FLOOR_SLACK;
    }

    public boolean isEmpty() {
        return windows.isEmpty();
    }

    public void clear() {
        windows.clear();
    }
}
