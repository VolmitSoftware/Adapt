package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.hud.HudMotion;
import art.arcane.adapt.client.ui.kit.KitScreen;
import art.arcane.adapt.client.ui.kit.UiEase;
import art.arcane.adapt.client.ui.kit.UiFade;
import art.arcane.adapt.client.ui.kit.UiMotion;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * The golem menu's motion on frame time: the open, the health bar following the value, a pulse where an item lands and
 * the button hover fade.
 */
final class GolemStageMotion {
    static final long HOVER_MILLIS = 90L;
    static final long PULSE_MILLIS = 260L;
    static final double HEALTH_TAU_MILLIS = 200.0;

    private final UiMotion motion;
    private final Map<Integer, UiFade> hovers = new HashMap<>();
    private final Map<Integer, Object> held = new HashMap<>();
    private final Map<Integer, Long> landedAt = new HashMap<>();
    private long openedAt = Long.MIN_VALUE;
    private double health = Double.NaN;
    private long healthAt;

    GolemStageMotion(UiMotion motion) {
        this.motion = Objects.requireNonNull(motion, "motion");
    }

    /** 0 to 1 through the open, eased; the clock starts at the first frame drawn. */
    float open() {
        if (openedAt == Long.MIN_VALUE) {
            openedAt = motion.now();
        }
        return UiEase.outCubic(motion.progress(openedAt, KitScreen.OPEN_MILLIS));
    }

    /** The health the bar shows this frame, gliding toward {@code target}; the first frame starts on it. */
    double health(long target) {
        long now = motion.now();
        if (Double.isNaN(health) || motion.reduced()) {
            health = target;
        } else {
            health = HudMotion.approach(health, target, now - healthAt, HEALTH_TAU_MILLIS);
        }
        healthAt = now;
        return health;
    }

    /**
     * Reads what each of {@code slots} holds and starts a pulse on a slot an item just landed in. Changes during the
     * open, or in more than one slot in the same frame, are the server filling the window and do not pulse.
     */
    void track(int[] slots, IntFunction<Object> holding) {
        boolean armed = open() >= 1.0F;
        int landedSlot = -1;
        int landings = 0;
        for (int slot : slots) {
            Object now = holding.apply(slot);
            boolean seen = held.containsKey(slot);
            Object before = held.put(slot, now);
            if (seen && now != null && !now.equals(before)) {
                landedSlot = slot;
                landings++;
            }
        }
        if (armed && landings == 1) {
            landedAt.put(landedSlot, motion.now());
        }
    }

    /** Forgets what the slots held, so the next {@link #track} only records. */
    void rebase() {
        held.clear();
        landedAt.clear();
    }

    /** 0 to 1 through the pulse on {@code slot}, or -1 when none is playing. */
    float pulse(int slot) {
        Long start = landedAt.get(slot);
        if (start == null) {
            return -1.0F;
        }
        float progress = motion.progress(start, PULSE_MILLIS);
        if (progress >= 1.0F) {
            landedAt.remove(slot);
            return -1.0F;
        }
        return progress;
    }

    /** How far the hover look on {@code slot} has faded in. */
    float hover(int slot, boolean hovered) {
        return hovers.computeIfAbsent(slot, (Integer key) -> new UiFade(HOVER_MILLIS)).update(motion, hovered);
    }
}
