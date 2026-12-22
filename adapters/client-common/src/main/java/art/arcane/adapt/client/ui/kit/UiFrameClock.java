package art.arcane.adapt.client.ui.kit;

/**
 * UI time on the game's clock: whole client ticks plus the partial tick of the frame being drawn. An animation read
 * from it moves on every frame and stays in step with the world, also when frames are drawn faster or slower than the
 * wall clock runs. It never goes backwards.
 */
public final class UiFrameClock {
    public static final long MILLIS_PER_TICK = 50L;
    private static final UiFrameClock GAME = new UiFrameClock();

    private long ticks;
    private float partial;
    private long last;

    /** The clock the running client advances. */
    public static UiFrameClock game() {
        return GAME;
    }

    /** One client tick passed. */
    public synchronized void tick() {
        ticks++;
        partial = 0.0F;
    }

    /** A frame is drawn {@code partialTick} of the way to the next tick. */
    public synchronized void frame(float partialTick) {
        partial = Float.isFinite(partialTick) ? Math.max(0.0F, Math.min(1.0F, partialTick)) : 0.0F;
    }

    /** Milliseconds since the clock started. */
    public synchronized long millis() {
        long now = ticks * MILLIS_PER_TICK + Math.round(partial * MILLIS_PER_TICK);
        if (now > last) {
            last = now;
        }
        return last;
    }
}
