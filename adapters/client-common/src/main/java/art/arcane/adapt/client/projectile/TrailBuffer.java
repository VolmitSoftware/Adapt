package art.arcane.adapt.client.projectile;

import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The last positions of a bolt, newest first, for its trail ribbon. */
public final class TrailBuffer {
    private final Vec3[] points;
    private int head;
    private int size;

    public TrailBuffer(int capacity) {
        this.points = new Vec3[Math.max(2, capacity)];
    }

    /** Adds a position unless it is the same as the newest one. */
    public void push(Vec3 point) {
        if (size > 0 && points[head].distanceSquared(point) < 1.0E-8D) {
            return;
        }
        head = (head + 1) % points.length;
        points[head] = point;
        size = Math.min(size + 1, points.length);
    }

    public int size() {
        return size;
    }

    /** Points newest first. */
    public List<Vec3> points() {
        List<Vec3> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            out.add(points[Math.floorMod(head - i, points.length)]);
        }
        return out;
    }

    /** Width share of point {@code index}: full at the head, thinning to nothing at the tail. */
    public float taper(int index) {
        if (size <= 1) {
            return 1.0F;
        }
        return 1.0F - (float) index / (size - 1);
    }

    public void clear() {
        size = 0;
    }
}
