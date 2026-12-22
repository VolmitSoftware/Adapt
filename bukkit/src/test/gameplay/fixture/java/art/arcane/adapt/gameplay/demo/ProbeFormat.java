package art.arcane.adapt.gameplay.demo;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

public final class ProbeFormat {
    private static final String HEADER = "ADAPT_QA DEMO PROBE refunds=%d golems=%d nearest=%s";
    private static final String NEAR = "ADAPT_QA DEMO NEAR nearest=%s";
    private static final String NO_GOLEM = "none";
    private static final String DISTANCE = "%.2f";
    private static final String LEVELS = " | levels";
    private static final String GOLEM = " | golem %s %s cores=%s at=%.1f,%.1f,%.1f dormant=%b";
    private static final String FIRED_COUNT = "ADAPT_QA DEMO FIRED_COUNT %s count=%d last=%s";
    private static final String NO_TICK = "none";
    private static final String COUNT_BLOCKS = "ADAPT_QA DEMO COUNT_BLOCKS count=%d volume=%d predicate=%s";
    private static final String ENTITY = "ADAPT_QA DEMO ENTITY count=%d %s";
    private static final String RESET_PROBES = "ADAPT_QA DEMO RESET_PROBES %s fires=%d scores=%d tags=%d storage=cleared";
    private static final String WALKIN = "ADAPT_QA DEMO WALKIN %s uuid=%s type=%s at=%.2f,%.2f,%.2f moved=%b goal=%s";

    private ProbeFormat() {
    }

    public static String header(int refunds, int golems, Double nearest) {
        return String.format(Locale.ROOT, HEADER, refunds, golems, distance(nearest));
    }

    public static String near(Double nearest) {
        return String.format(Locale.ROOT, NEAR, distance(nearest));
    }

    public static Double nearest(Collection<Double> distances) {
        Double smallest = null;
        for (Double candidate : distances) {
            if (smallest == null || candidate < smallest) {
                smallest = candidate;
            }
        }
        return smallest;
    }

    public static String levels(Map<String, Integer> levels) {
        StringBuilder out = new StringBuilder(LEVELS);
        for (Map.Entry<String, Integer> entry : levels.entrySet()) {
            if (entry.getValue() > 0) {
                out.append(' ').append(entry.getKey()).append('=').append(entry.getValue());
            }
        }
        return out.toString();
    }

    public static String golem(String body, String mode, String cores, double x, double y, double z, boolean dormant) {
        return String.format(Locale.ROOT, GOLEM, body, mode, cores, x, y, z, dormant);
    }

    /** Fires of a mutated adaptation since reset-probes and the server tick of the last one. */
    public static String firedCount(String adaptation, int count, Long lastTick) {
        return String.format(Locale.ROOT, FIRED_COUNT, adaptation, count, lastTick == null ? NO_TICK : lastTick.toString());
    }

    public static String countBlocks(int count, int volume, String predicate) {
        return String.format(Locale.ROOT, COUNT_BLOCKS, count, volume, predicate);
    }

    public static String entity(int count, String json) {
        return String.format(Locale.ROOT, ENTITY, count, json);
    }

    public static String resetProbes(String player, int fires, int scores, int tags) {
        return String.format(Locale.ROOT, RESET_PROBES, player, fires, scores, tags);
    }

    /** The walk-in's spawn point relative to the origin; moved is true when the requested point was in a camera's view. */
    public static String walkin(String tag, String uuid, String type, double x, double y, double z, boolean moved, String goal) {
        return String.format(Locale.ROOT, WALKIN, tag, uuid, type, x, y, z, moved, goal);
    }

    private static String distance(Double blocks) {
        return blocks == null ? NO_GOLEM : String.format(Locale.ROOT, DISTANCE, blocks);
    }
}
