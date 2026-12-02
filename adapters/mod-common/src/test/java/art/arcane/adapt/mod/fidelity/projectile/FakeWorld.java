package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A flat floor at {@code floorY}, an optional wall at {@code wallX}, and point creatures with a hit radius. */
final class FakeWorld implements Collider {
    record Creature(int id, Vec3 at) {
    }

    private final double floorY;
    private final double wallX;
    private final List<Creature> creatures = new ArrayList<>();

    FakeWorld(double floorY, double wallX) {
        this.floorY = floorY;
        this.wallX = wallX;
    }

    FakeWorld creature(int id, Vec3 at) {
        creatures.add(new Creature(id, at));
        return this;
    }

    @Override
    public Contact sweep(Vec3 from, Vec3 to, boolean entities, Set<Integer> skip) {
        double best = Double.POSITIVE_INFINITY;
        Contact found = null;
        Vec3 delta = to.subtract(from);
        if (entities) {
            for (Creature creature : creatures) {
                if (skip.contains(creature.id())) {
                    continue;
                }
                double t = closest(from, delta, creature.at());
                Vec3 point = from.add(delta.multiply(t));
                if (point.distance(creature.at()) <= 0.5D && t < best) {
                    best = t;
                    found = Contact.entity(point, creature.id());
                }
            }
        }
        if (to.y() < floorY && from.y() >= floorY) {
            double t = (from.y() - floorY) / (from.y() - to.y());
            if (t < best) {
                best = t;
                Vec3 point = from.add(delta.multiply(t));
                found = Contact.block(point, Vec3.UP, new BlockPos((int) Math.floor(point.x()), (int) floorY - 1,
                        (int) Math.floor(point.z())));
            }
        }
        if (!Double.isNaN(wallX) && from.x() < wallX && to.x() >= wallX) {
            double t = (wallX - from.x()) / (to.x() - from.x());
            if (t < best) {
                Vec3 point = from.add(delta.multiply(t));
                found = Contact.block(point, new Vec3(-1.0D, 0.0D, 0.0D), new BlockPos((int) wallX,
                        (int) Math.floor(point.y()), (int) Math.floor(point.z())));
            }
        }
        return found;
    }

    private static double closest(Vec3 from, Vec3 delta, Vec3 point) {
        double length = delta.lengthSquared();
        if (length < 1.0E-12D) {
            return 0.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, point.subtract(from).dot(delta) / length));
    }
}
