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

        SkinView view();

        void apply(SkinView skin);
    }

    private record Shown(Target target, Object world) {
    }

    private final LongSupplier clock;
    private SkinView pending;
    private long pendingSince;
    private Shown open;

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
        if (open != null && open.target().skinId() == skin.skinId()) {
            open.target().apply(skin);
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
        return claim(window, null, null);
    }

    /** Claims an announcement, or keeps the visible skin when the caller has matched the same active container. */
    SkinView claim(SkinPlan.Window window, Target retitled, Object world) {
        SkinView waiting = pending();
        pending = null;
        if (waiting == null && retitled != null && world != null
                && open != null && open.target() == retitled && open.world() == world) {
            waiting = retitled.view();
        }
        return waiting != null && window != null && waiting.rows() == window.rows() && window.fits(waiting.skin()) ? waiting : null;
    }

    void shown(Target target, Object world) {
        open = new Shown(Objects.requireNonNull(target, "target"), world);
    }

    public void hidden(Target target) {
        if (open != null && open.target() == target) {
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
