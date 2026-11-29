package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.net.SkinSink;
import art.arcane.adapt.client.protocol.SkinView;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Pairs a server skin with the chest or dispenser container that follows it. At most one skin waits: the next container
 * the client creates takes it when it is a generic chest or dispenser with the same row count whose grid holds the skin,
 * and drops it otherwise, and a skin no container
 * took within {@link #PENDING_MILLIS} is dropped. Updates reach only the open skinned chest of the same skin id. Call
 * from the client thread.
 */
public final class SkinBinding implements SkinSink {
    public static final long PENDING_MILLIS = 2000L;

    /** An open skinned chest. */
    public interface Target {
        int skinId();

        void apply(SkinView skin);
    }

    private final LongSupplier clock;
    private SkinView pending;
    private long pendingSince;
    private Target open;

    public SkinBinding(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void open(SkinView skin) {
        pending = Objects.requireNonNull(skin, "skin");
        pendingSince = clock.getAsLong();
    }

    @Override
    public void update(SkinView skin) {
        if (open != null && open.skinId() == skin.skinId()) {
            open.apply(skin);
            return;
        }
        SkinView waiting = pending();
        if (waiting != null && waiting.skinId() == skin.skinId()) {
            pending = skin;
        }
    }

    @Override
    public void reset() {
        pending = null;
        open = null;
    }

    /**
     * A container is being created: {@code window} is the generic chest or dispenser it opens as, null for any other
     * container. Returns the waiting skin when it has the window's row count and lies on its grid, or null; either way
     * nothing waits afterwards.
     */
    public SkinView claim(SkinPlan.Window window) {
        SkinView waiting = pending();
        pending = null;
        return waiting != null && window != null && waiting.rows() == window.rows() && window.fits(waiting.skin()) ? waiting : null;
    }

    public void shown(Target target) {
        open = Objects.requireNonNull(target, "target");
    }

    public void hidden(Target target) {
        if (open == target) {
            open = null;
        }
    }

    private SkinView pending() {
        if (pending != null && clock.getAsLong() - pendingSince > PENDING_MILLIS) {
            pending = null;
        }
        return pending;
    }
}
