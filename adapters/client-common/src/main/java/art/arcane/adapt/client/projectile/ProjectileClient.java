package art.arcane.adapt.client.projectile;

import art.arcane.adapt.mod.fidelity.projectile.FlightMath;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Style renderers of thrown items, thrown blocks, bolts and hooks: trail, spin and rope state per entity. */
public final class ProjectileClient {
    public static final int TRAIL_LENGTH = 12;
    public static final int ROPE_SEGMENTS = 16;

    private static final Map<Integer, TrailBuffer> TRAILS = new ConcurrentHashMap<>();

    private ProjectileClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
    }

    /** Records a bolt's position for its trail; renderers call it once per client tick. */
    public static TrailBuffer trail(int entityId, Vec3 position) {
        TrailBuffer trail = TRAILS.computeIfAbsent(entityId, (Integer id) -> new TrailBuffer(TRAIL_LENGTH));
        trail.push(position);
        return trail;
    }

    public static void forget(int entityId) {
        TRAILS.remove(entityId);
    }

    /** Spin angle of a thrown thing between two synced ticks. */
    public static float spin(float previous, float current, float partialTick) {
        return FlightMath.lerpAngle(previous, current, partialTick);
    }

    /** Points of a hook's rope from the owner's hand to the hook. */
    public static List<Vec3> rope(Vec3 hand, Vec3 hook, double length) {
        return FlightMath.sag(hand, hook, length, ROPE_SEGMENTS);
    }

    public static void reset() {
        TRAILS.clear();
    }
}
