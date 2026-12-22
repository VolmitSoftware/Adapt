package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.world.FlyInPath;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Real item models flying in the world, drawn by the world pass on every mod client. Fly-in frames show their models
 * through {@link #show} once per tick; a cue starts one with {@link #launch}, which then flies by itself. The frame
 * draws each model eased from last tick's pose, and a key not shown again is dropped.
 */
public final class ItemFlight {
    private static final Map<Object, Entry> SHOWN = new ConcurrentHashMap<>();
    private static final Map<Launch, int[]> LAUNCHED = new ConcurrentHashMap<>();
    private static volatile long clock;

    private ItemFlight() {
    }

    /** One item model: {@code scale} sizes it as {@link FlyInPath#ITEM_SCALE} does a dropped item. */
    public record Model(Id item, Vec3 position, Quat rotation, double scale) {
    }

    private record Launch(long cue, Id item, Vec3 from, Vec3 to, int travelTicks, double arc, double spin) {
    }

    private static final class Entry {
        private Model previous;
        private Model current;
        private long shown;
    }

    /**
     * The model {@code elapsed} ticks into a flight of {@code travel} from {@code from} to {@code to}; it shrinks into
     * {@code to} over the last {@link FlyInPath#SHRINK_TICKS} when {@code shrinks}.
     */
    public static Model model(Id item, Vec3 from, Vec3 to, double arc, double elapsed, int travel,
                              FlyInSpec.Orientation orientation, double spinPerTick, boolean shrinks) {
        double progress = Math.max(0.0D, Math.min(1.0D, elapsed / Math.max(1, travel)));
        Vec3 tangent = FlyInPath.tangent(from, to, arc, progress);
        return new Model(item, FlyInPath.at(from, to, arc, progress),
                FlyInPath.turn(orientation, tangent, elapsed, spinPerTick), FlyInPath.scale(elapsed, travel, shrinks));
    }

    /** Shows {@code model} under {@code key} for this tick; shown every tick it moves smoothly. */
    public static void show(Object key, Model model) {
        Entry entry = SHOWN.computeIfAbsent(key, (Object ignored) -> new Entry());
        long now = clock;
        if (entry.current == null || entry.shown < now - 1L) {
            entry.previous = model;
        } else if (entry.shown != now) {
            entry.previous = entry.current;
        }
        entry.current = model;
        entry.shown = now;
    }

    /**
     * Flies the real {@code item} from {@code from} to {@code to} over {@code travelTicks} for the cue {@code k}, on an
     * arc of height {@code arc}, turning {@code spin} radians a tick about the vertical and shrinking into {@code to} over
     * the last three ticks. It flies by itself once started. Call it once, on the tick the item leaves (for example
     * {@code if (k.age() == 4)}): only an identical call from the same cue while it flies is ignored, so endpoints
     * that move from tick to tick start a new item each tick, and a call after it lands starts it again.
     */
    public static void launch(CueKit k, Id item, Vec3 from, Vec3 to, int travelTicks, double arc, double spin) {
        if (item == null || from == null || to == null) {
            return;
        }
        LAUNCHED.putIfAbsent(new Launch(k.seed(), item, from, to, Math.max(1, travelTicks), arc, spin), new int[1]);
    }

    /** One client tick: launched models move on, then models not shown during the tick that ends are dropped. */
    public static void tick() {
        for (Iterator<Map.Entry<Launch, int[]>> iterator = LAUNCHED.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<Launch, int[]> running = iterator.next();
            Launch launch = running.getKey();
            int elapsed = ++running.getValue()[0];
            if (elapsed > launch.travelTicks()) {
                iterator.remove();
                continue;
            }
            show(launch, model(launch.item(), launch.from(), launch.to(), launch.arc(), elapsed, launch.travelTicks(),
                    FlyInSpec.Orientation.SPIN, launch.spin(), true));
        }
        long ended = clock;
        clock = ended + 1L;
        SHOWN.values().removeIf((Entry entry) -> entry.shown != ended);
    }

    /** The models of this frame, each eased {@code partialTick} of the way from last tick's pose. */
    public static List<Model> frame(float partialTick) {
        List<Model> out = new ArrayList<>(SHOWN.size());
        double t = Math.max(0.0D, Math.min(1.0D, partialTick));
        for (Entry entry : SHOWN.values()) {
            Model from = entry.previous;
            Model to = entry.current;
            if (from == null || to == null || !from.item().equals(to.item())) {
                if (to != null && to.scale() > 0.0D) {
                    out.add(to);
                }
                continue;
            }
            double scale = from.scale() + ((to.scale() - from.scale()) * t);
            if (scale <= 0.0D) {
                continue;
            }
            Vec3 position = from.position().add(to.position().subtract(from.position()).multiply(t));
            out.add(new Model(to.item(), position, blend(from.rotation(), to.rotation(), t), scale));
        }
        return out;
    }

    public static void clear() {
        LAUNCHED.clear();
        SHOWN.clear();
    }

    /** The rotation {@code t} of the short way from {@code a} to {@code b}, normalised; close enough for one tick. */
    static Quat blend(Quat a, Quat b, double t) {
        double dot = (a.x() * b.x()) + (a.y() * b.y()) + (a.z() * b.z()) + (a.w() * b.w());
        double sign = dot < 0.0D ? -1.0D : 1.0D;
        double x = a.x() + (((b.x() * sign) - a.x()) * t);
        double y = a.y() + (((b.y() * sign) - a.y()) * t);
        double z = a.z() + (((b.z() * sign) - a.z()) * t);
        double w = a.w() + (((b.w() * sign) - a.w()) * t);
        double length = Math.sqrt((x * x) + (y * y) + (z * z) + (w * w));
        if (length < 1.0E-9D) {
            return b;
        }
        return new Quat((float) (x / length), (float) (y / length), (float) (z / length), (float) (w / length));
    }
}
