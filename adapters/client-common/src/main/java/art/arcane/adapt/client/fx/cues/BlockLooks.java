package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Architect's looks held on one block or target. A cue names its look with the text argument {@code key} and an
 * integer {@code stamp}: the cue with the highest stamp for a key draws, an older one fades out over
 * {@link CueRuntime#RELEASE_TICKS}, and a cue with flag {@code clear} ends the key's look and draws nothing.
 */
final class BlockLooks {
    private static final int MAX_KEYS = 512;
    private static final Map<String, Look> LOOKS = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Look> eldest) {
            return size() > MAX_KEYS;
        }
    };
    private static final Map<String, int[]> SEEN = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, int[]> eldest) {
            return size() > MAX_KEYS * 4;
        }
    };

    private BlockLooks() {
    }

    /** The newest stamp seen for a key, whether it cleared the look, and how far each older stamp has faded. */
    private static final class Look {
        private final int stamp;
        private final boolean clear;
        private final Map<Integer, Integer> fading = new HashMap<>();

        private Look(int stamp, boolean clear) {
            this.stamp = stamp;
            this.clear = clear;
        }
    }

    /**
     * How strongly this cue draws its look this tick, 0 to 1: 1 while it holds the newest stamp for its key (or has no
     * key), falling to 0 over {@link CueRuntime#RELEASE_TICKS} of its own ticks once a newer cue takes the key, and 0
     * for a clear.
     */
    static double share(CueKit k) {
        String key = k.args().text("key", null);
        if (key == null) {
            return 1.0D;
        }
        int stamp = k.integer("stamp", 0);
        boolean clear = k.flag("clear");
        synchronized (LOOKS) {
            Look look = LOOKS.get(key);
            if (look == null || stamp > look.stamp) {
                look = new Look(stamp, clear);
                LOOKS.put(key, look);
            }
            if (clear) {
                return 0.0D;
            }
            if (stamp == look.stamp && !look.clear) {
                return 1.0D;
            }
            int step = look.fading.merge(stamp, 1, Integer::sum);
            return Shells.ease(1.0D - (double) step / CueRuntime.RELEASE_TICKS);
        }
    }

    /** A counter kept for {@code id} from tick to tick, 0 when new; the newest few thousand are kept. */
    static int[] counter(String id) {
        synchronized (SEEN) {
            return SEEN.computeIfAbsent(id, (String ignored) -> new int[1]);
        }
    }

    /** The name of the instance a cue draws for: its anchor entity, else its key, else its anchor block. */
    static String instance(CueKit k) {
        if (k.entityId() >= 0) {
            return "e" + k.entityId() + "@" + block(k.anchor().x(), k.anchor().y(), k.anchor().z());
        }
        String key = k.args().text("key", null);
        if (key != null) {
            return "k" + key + "#" + k.integer("stamp", 0);
        }
        return "a" + block(k.anchor().x(), k.anchor().y(), k.anchor().z());
    }

    private static String block(double x, double y, double z) {
        return (int) Math.floor(x) + "," + (int) Math.floor(y) + "," + (int) Math.floor(z);
    }
}
