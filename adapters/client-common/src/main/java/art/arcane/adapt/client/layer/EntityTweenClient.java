package art.arcane.adapt.client.layer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entity scales the server eases: the curve arrives once, one value per server tick, and each frame draws the blend
 * between the two around it. A tween that replaces a running one starts from what was on screen and drifts onto its own
 * curve, so nothing jumps. After the curve the last value holds until the entity's synced scale reaches it.
 */
public final class EntityTweenClient {
    private static final int SETTLE_TICKS = 40;
    private static final float SETTLED = 0.005F;
    private static final Map<Integer, Tween> TWEENS = new ConcurrentHashMap<>();
    private static long ticks;

    private EntityTweenClient() {
    }

    public static void accept(FxFrame.EntityTween frame) {
        List<Float> scales = frame.scales();
        float[] curve = new float[scales.size()];
        for (int index = 0; index < curve.length; index++) {
            curve[index] = scales.get(index);
        }
        Tween before = TWEENS.get(frame.entityId());
        float offset = before == null ? 0.0F : before.at(ticks - before.start) - curve[0];
        TWEENS.put(frame.entityId(), new Tween(curve, ticks, offset));
    }

    public static void tick() {
        ticks++;
        if (!TWEENS.isEmpty()) {
            TWEENS.values().removeIf((Tween tween) -> ticks - tween.start > tween.curve.length + SETTLE_TICKS);
        }
    }

    /** The scale to draw {@code entityId} at this frame: the eased one while a tween runs, else {@code own}. */
    public static float scale(int entityId, float own, float partialTick) {
        if (TWEENS.isEmpty()) {
            return own;
        }
        Tween tween = TWEENS.get(entityId);
        if (tween == null) {
            return own;
        }
        float age = (ticks - tween.start) + partialTick;
        if (age >= tween.curve.length - 1) {
            float last = tween.curve[tween.curve.length - 1];
            if (Math.abs(own - last) <= SETTLED) {
                TWEENS.remove(entityId, tween);
                return own;
            }
            return last;
        }
        return tween.at(age);
    }

    public static void reset() {
        TWEENS.clear();
    }

    static float blend(float[] curve, float offset, float age) {
        int last = curve.length - 1;
        if (last <= 0 || age >= last) {
            return curve[last];
        }
        float clamped = Math.max(0.0F, age);
        int index = (int) clamped;
        float share = clamped - index;
        float value = curve[index] + (curve[index + 1] - curve[index]) * share;
        return value + offset * (1.0F - clamped / last);
    }

    private record Tween(float[] curve, long start, float offset) {
        float at(float age) {
            return blend(curve, offset, age);
        }
    }
}
