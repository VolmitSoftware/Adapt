package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * The marks the Adapt client mod draws (MarkClient.visible(): outlines, boxes, ghosts, lines, text), read reflectively so
 * the bridge still builds and runs without the Adapt mod. "drawing" is what shows now; "seen" is every mark that showed
 * on any client tick since the last clear-events, so a mark that expired before the read still counts.
 */
final class MarkProbe {
    private static final String CLIENT = "art.arcane.adapt.client.marks.MarkClient";
    private static final int SEEN_LIMIT = 512;
    private static final long MILLIS_PER_TICK = 50L;
    private static final int NO_COLOR = -1;
    private static final Map<String, JsonObject> SEEN = new LinkedHashMap<>();
    private static Method visible;
    private static Accessors accessors;
    private static boolean resolved;
    private static boolean armed;
    private static String error;

    private record Accessors(Method frame, Method expiresAt, Method bounds, Method channel, Method key, Method kind,
                             Method entityId, Method blockState, Method color, Method alpha, Method width,
                             Method filled, Method throughWalls, Method durationTicks, Method text) {
    }

    private MarkProbe() {
    }

    /** Starts a fresh seen log; sampling runs from the first call on. */
    static synchronized void reset() {
        SEEN.clear();
        armed = true;
    }

    /** Adds every mark showing this tick to the seen log. */
    static synchronized void tick(long tick) {
        if (!armed || error != null) {
            return;
        }
        try {
            List<?> marks = marks();
            if (marks == null) {
                return;
            }
            long now = System.currentTimeMillis();
            for (Object mark : marks) {
                Accessors read = accessors(mark);
                Object frame = read.frame().invoke(mark);
                String id = read.channel().invoke(frame) + "\n" + read.key().invoke(frame);
                JsonObject entry = SEEN.get(id);
                if (entry == null) {
                    if (SEEN.size() >= SEEN_LIMIT) {
                        continue;
                    }
                    entry = describe(mark, now);
                    entry.addProperty("firstTick", tick);
                    SEEN.put(id, entry);
                }
                entry.addProperty("lastTick", tick);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            error = failure.toString();
        }
    }

    /**
     * {available, drawing, seen, seenSummary, drawingSummary}: the summaries are the sorted distinct
     * "channel kind #rrggbb" of each list, so an assert can match one ability's marks in one string.
     */
    static synchronized JsonObject snapshot() {
        JsonObject result = new JsonObject();
        JsonArray drawing = new JsonArray();
        try {
            List<?> marks = marks();
            result.addProperty("available", marks != null);
            if (marks != null) {
                long now = System.currentTimeMillis();
                for (Object mark : marks) {
                    drawing.add(describe(mark, now));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            error = failure.toString();
            result.addProperty("available", false);
        }
        JsonArray seen = new JsonArray();
        for (JsonObject entry : SEEN.values()) {
            seen.add(entry.deepCopy());
        }
        result.addProperty("armed", armed);
        result.add("drawing", drawing);
        result.add("drawingSummary", summary(drawing));
        result.add("seen", seen);
        result.add("seenSummary", summary(seen));
        if (error != null) {
            result.addProperty("error", error);
        }
        return result;
    }

    private static List<?> marks() throws ReflectiveOperationException {
        if (!resolved) {
            resolved = true;
            try {
                visible = Class.forName(CLIENT).getMethod("visible");
            } catch (ClassNotFoundException absent) {
                visible = null;
            }
        }
        return visible == null ? null : (List<?>) visible.invoke(null);
    }

    private static Accessors accessors(Object mark) throws ReflectiveOperationException {
        if (accessors == null) {
            Class<?> type = mark.getClass();
            Method frame = type.getMethod("frame");
            Class<?> frameType = frame.getReturnType();
            accessors = new Accessors(frame, type.getMethod("expiresAt"), type.getMethod("bounds"),
                    frameType.getMethod("channel"), frameType.getMethod("key"), frameType.getMethod("kind"),
                    frameType.getMethod("entityId"), frameType.getMethod("blockState"), frameType.getMethod("color"),
                    frameType.getMethod("alpha"), frameType.getMethod("width"), frameType.getMethod("filled"),
                    frameType.getMethod("throughWalls"), frameType.getMethod("durationTicks"),
                    frameType.getMethod("text"));
        }
        return accessors;
    }

    private static JsonObject describe(Object mark, long now) throws ReflectiveOperationException {
        Accessors read = accessors(mark);
        Object frame = read.frame().invoke(mark);
        JsonObject entry = new JsonObject();
        entry.addProperty("channel", String.valueOf(read.channel().invoke(frame)));
        entry.addProperty("key", String.valueOf(read.key().invoke(frame)));
        entry.addProperty("kind", String.valueOf(read.kind().invoke(frame)));
        JsonArray bounds = new JsonArray();
        for (double value : (double[]) read.bounds().invoke(mark)) {
            bounds.add(value);
        }
        entry.add("bounds", bounds);
        int entityId = (Integer) read.entityId().invoke(frame);
        if (entityId >= 0) {
            entry.addProperty("entityId", entityId);
        }
        Object block = read.blockState().invoke(frame);
        entry.addProperty("block", block == null || String.valueOf(block).isEmpty() ? null : String.valueOf(block));
        int color = (Integer) read.color().invoke(frame);
        entry.addProperty("color", color == NO_COLOR ? null : String.format(Locale.ROOT, "#%06x", color & 0xFFFFFF));
        entry.addProperty("alpha", (Float) read.alpha().invoke(frame));
        entry.addProperty("width", (Float) read.width().invoke(frame));
        entry.addProperty("filled", (Boolean) read.filled().invoke(frame));
        entry.addProperty("throughWalls", (Boolean) read.throughWalls().invoke(frame));
        int duration = (Integer) read.durationTicks().invoke(frame);
        entry.addProperty("durationTicks", duration);
        long expires = (Long) read.expiresAt().invoke(mark);
        entry.addProperty("remainingTicks", expires == Long.MAX_VALUE ? null : Math.max(0L, (expires - now) / MILLIS_PER_TICK));
        Object text = read.text().invoke(frame);
        if (text != null && !String.valueOf(text).isEmpty()) {
            entry.addProperty("text", String.valueOf(text));
        }
        return entry;
    }

    private static JsonArray summary(JsonArray marks) {
        TreeSet<String> lines = new TreeSet<>();
        for (int index = 0; index < marks.size(); index++) {
            JsonObject mark = marks.get(index).getAsJsonObject();
            String color = mark.get("color").isJsonNull() ? "-" : mark.get("color").getAsString();
            lines.add(mark.get("channel").getAsString() + " " + mark.get("kind").getAsString() + " " + color);
        }
        JsonArray result = new JsonArray();
        lines.forEach(result::add);
        return result;
    }
}
