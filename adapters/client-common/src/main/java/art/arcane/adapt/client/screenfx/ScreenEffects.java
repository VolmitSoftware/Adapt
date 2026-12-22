package art.arcane.adapt.client.screenfx;

import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The screen effects running on this client, each fading in, holding and fading out on the wall clock. Every effect id
 * has two layers: a held one (hold below 0) that lasts until stopped, and a timed one for pulses, which shows over the
 * held layer and leaves it running underneath. A frame for a layer that is already showing continues from the level it
 * shows now, so a server that sends the same effect again and again never restarts the fade. Every layer rises over at
 * least {@link ScreenFx#MIN_FADE_IN_TICKS}. A timed frame arriving within {@link ScreenFx#PULSE_SPACING_TICKS} of the
 * last accepted one for the same id is dropped when it only repeats it: the same colour, no stronger, and no hold past
 * the one already running. Any other frame takes over from the level shown now, so repeated pulses cannot flicker and
 * a different warning on the same id is never lost.
 */
final class ScreenEffects {
    private static final long MILLIS_PER_TICK = 50L;
    private static final long PULSE_SPACING_MILLIS = ScreenFx.PULSE_SPACING_TICKS * MILLIS_PER_TICK;

    private final Map<Id, Layer> held = new HashMap<>();
    private final Map<Id, Layer> timed = new HashMap<>();
    private final Map<Id, Pulse> lastPulse = new HashMap<>();

    /** One drawn layer of a running effect: its intensity now, strength included, and its colour. */
    record Shown(Id effect, float intensity, int color) {
    }

    synchronized void start(FxFrame.ScreenFx frame, long nowMillis) {
        boolean isHeld = frame.holdTicks() < 0;
        if (!isHeld) {
            Pulse last = lastPulse.get(frame.effect());
            if (last != null && last.repeatedBy(frame, nowMillis)) {
                return;
            }
            lastPulse.put(frame.effect(), new Pulse(frame, nowMillis));
        }
        Map<Id, Layer> layers = isHeld ? held : timed;
        Layer current = layers.get(frame.effect());
        float from = current == null ? 0.0F : current.level(nowMillis);
        layers.put(frame.effect(), new Layer(frame, nowMillis, from, Long.MAX_VALUE, 0.0F));
    }

    synchronized void stop(Id effect, long nowMillis) {
        stop(held, effect, nowMillis);
        stop(timed, effect, nowMillis);
    }

    /** Whether a held layer of {@code effect} is showing and not fading out. */
    synchronized boolean holding(Id effect) {
        Layer layer = held.get(effect);
        return layer != null && layer.stoppedAt() == Long.MAX_VALUE;
    }

    synchronized void clear() {
        held.clear();
        timed.clear();
        lastPulse.clear();
    }

    /** Intensity from 0 to 1 of one effect, the stronger layer, strength included; 0 when it is not running. */
    synchronized float intensity(Id effect, long nowMillis) {
        return Math.max(level(held, effect, nowMillis), level(timed, effect, nowMillis));
    }

    /** The colour of the strongest layer of an effect, or {@code fallback}. */
    synchronized int color(Id effect, int fallback, long now) {
        Layer heldLayer = held.get(effect);
        Layer timedLayer = timed.get(effect);
        Layer strongest = heldLayer;
        if (timedLayer != null && (heldLayer == null || timedLayer.level(now) > heldLayer.level(now))) {
            strongest = timedLayer;
        }
        return strongest == null || strongest.frame().color() == FxFrame.NO_COLOR ? fallback : strongest.frame().color();
    }

    synchronized List<Id> active() {
        List<Id> ids = new ArrayList<>(held.keySet());
        for (Id id : timed.keySet()) {
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** Every layer to draw now, held layers first so a pulse shows over them; finished layers are dropped. */
    synchronized List<Shown> shown(long nowMillis) {
        List<Shown> shown = new ArrayList<>();
        collect(held, nowMillis, shown);
        collect(timed, nowMillis, shown);
        return shown;
    }

    private static void collect(Map<Id, Layer> layers, long now, List<Shown> shown) {
        Iterator<Map.Entry<Id, Layer>> iterator = layers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Id, Layer> entry = iterator.next();
            Layer layer = entry.getValue();
            if (layer.finished(now)) {
                iterator.remove();
                continue;
            }
            float level = layer.level(now);
            if (level > 0.0F) {
                shown.add(new Shown(entry.getKey(), level, layer.frame().color()));
            }
        }
    }

    private static float level(Map<Id, Layer> layers, Id effect, long now) {
        Layer layer = layers.get(effect);
        if (layer == null) {
            return 0.0F;
        }
        if (layer.finished(now)) {
            layers.remove(effect);
            return 0.0F;
        }
        return layer.level(now);
    }

    private static void stop(Map<Id, Layer> layers, Id effect, long now) {
        Layer current = layers.get(effect);
        if (current != null && current.stoppedAt() == Long.MAX_VALUE) {
            layers.put(effect, new Layer(current.frame(), current.startedAt(), current.from(), now, current.level(now)));
        }
    }

    /** The last timed frame accepted for an id, and when. */
    private record Pulse(FxFrame.ScreenFx frame, long at) {
        boolean repeatedBy(FxFrame.ScreenFx next, long now) {
            if (now - at >= PULSE_SPACING_MILLIS || next.color() != frame.color() || next.strength() > frame.strength()) {
                return false;
            }
            long holdEnds = at + fadeInMillis(frame) + frame.holdTicks() * MILLIS_PER_TICK;
            return now + next.holdTicks() * MILLIS_PER_TICK <= Math.max(now, holdEnds);
        }
    }

    private static long fadeInMillis(FxFrame.ScreenFx frame) {
        return Math.max(ScreenFx.MIN_FADE_IN_TICKS, frame.fadeInTicks()) * MILLIS_PER_TICK;
    }

    /** One layer: rises from {@code from} to the frame's strength, holds, then falls to 0. Levels include strength. */
    private record Layer(FxFrame.ScreenFx frame, long startedAt, float from, long stoppedAt, float levelAtStop) {
        float level(long now) {
            long fadeOut = frame.fadeOutTicks() * MILLIS_PER_TICK;
            if (stoppedAt != Long.MAX_VALUE) {
                if (fadeOut <= 0L) {
                    return 0.0F;
                }
                return levelAtStop * Math.max(0.0F, 1.0F - ((now - stoppedAt) / (float) fadeOut));
            }
            float strength = frame.strength();
            long elapsed = Math.max(0L, now - startedAt);
            long fadeIn = fadeInMillis();
            if (elapsed < fadeIn) {
                return from + ((strength - from) * (elapsed / (float) fadeIn));
            }
            if (frame.holdTicks() < 0) {
                return strength;
            }
            long heldUntil = fadeIn + (frame.holdTicks() * MILLIS_PER_TICK);
            if (elapsed < heldUntil) {
                return strength;
            }
            if (fadeOut <= 0L) {
                return 0.0F;
            }
            return strength * Math.max(0.0F, 1.0F - ((elapsed - heldUntil) / (float) fadeOut));
        }

        boolean finished(long now) {
            long fadeOut = frame.fadeOutTicks() * MILLIS_PER_TICK;
            if (stoppedAt != Long.MAX_VALUE) {
                return now - stoppedAt >= fadeOut;
            }
            if (frame.holdTicks() < 0) {
                return false;
            }
            long end = fadeInMillis() + frame.holdTicks() * MILLIS_PER_TICK + fadeOut;
            return now - startedAt >= Math.max(1L, end);
        }

        private long fadeInMillis() {
            return ScreenEffects.fadeInMillis(frame);
        }
    }
}
