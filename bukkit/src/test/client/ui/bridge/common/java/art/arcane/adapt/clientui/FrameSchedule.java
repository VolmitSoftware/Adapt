package art.arcane.adapt.clientui;

/**
 * Fixed-step frame plan for footage. Every captured client tick owns exactly {@code fps/20} frames, rendered at partial ticks
 * {@code k/(fps/20)} with frame index {@code (fps/20)*tick + k}. A tick that ends before the loop renders it repeats the previous
 * frame and counts as dropped. Holds no game types so it runs under a plain JVM.
 */
final class FrameSchedule {
    static final int TICKS_PER_SECOND = 20;

    private final int perTick;
    private long tickLimit;
    private long begun;
    private long planned;
    private long dropped;
    private long leading;

    FrameSchedule(int fps, long tickLimit) {
        if (fps < TICKS_PER_SECOND || fps % TICKS_PER_SECOND != 0) {
            throw new IllegalArgumentException("fps must be a positive multiple of " + TICKS_PER_SECOND + ", got " + fps);
        }
        if (tickLimit <= 0) {
            throw new IllegalArgumentException("Expected a positive tick cap, got " + tickLimit);
        }
        perTick = fps / TICKS_PER_SECOND;
        this.tickLimit = tickLimit;
    }

    /** Ends the take after {@code ticks} captured ticks (never below what is already planned, never above the cap). */
    void limit(long ticks) {
        tickLimit = Math.max(Math.max(1L, planned), Math.min(tickLimit, ticks));
        begun = Math.min(begun, tickLimit);
    }

    void tickBegan() {
        if (begun < tickLimit) {
            begun++;
        }
    }

    /** The frames owed since the last plan, or null when no tick began since then. Only the newest tick can still be rendered. */
    Plan plan() {
        if (planned == begun) {
            return null;
        }
        if (planned == 0 && begun > 1) {
            // Starting the encoder can stall the render thread across a tick; those ticks were never on screen, so the take starts later.
            leading += begun - 1;
            begun = 1;
        }
        long tick = begun - 1;
        int duplicates = Math.toIntExact((tick - planned) * perTick);
        dropped += duplicates;
        planned = begun;
        return new Plan(tick, perTick, duplicates);
    }

    void duplicated(int frames) {
        dropped += frames;
    }

    boolean full() {
        return planned == tickLimit;
    }

    long ticks() {
        return planned;
    }

    long ticksLimit() {
        return tickLimit;
    }

    long frames() {
        return planned * perTick;
    }

    long dropped() {
        return dropped;
    }

    /** Ticks that began after the start but before the first render, left out of the take. */
    long leading() {
        return leading;
    }

    int perTick() {
        return perTick;
    }

    /** Render {@code perTick} frames of {@code tick}, after writing {@code duplicates} repeats of the previous frame. */
    record Plan(long tick, int perTick, int duplicates) {
        long index(int k) {
            return tick * perTick + k;
        }

        float partial(int k) {
            return (float) k / perTick;
        }

        float step() {
            return 1.0F / perTick;
        }
    }
}
