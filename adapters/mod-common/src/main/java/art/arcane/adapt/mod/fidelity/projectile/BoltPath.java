package art.arcane.adapt.mod.fidelity.projectile;

import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The line a bolt will fly, stepped with the same flight as the bolt itself: each tick's position, and where it bounces
 * off a block, passes through a creature or stops. {@code bounceSpeedUp} scales the speed after each bounce, the way
 * Ricochet Bolt steers its bolts.
 */
public final class BoltPath {
    private BoltPath() {
    }

    public static Path trace(BoltSpec spec, Vec3 from, Vec3 velocity, Collider world, double bounceSpeedUp, int ticks) {
        BoltFlight flight = new BoltFlight(spec, from, velocity, -1);
        List<Vec3> points = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        points.add(from);
        for (int tick = 0; tick < ticks && flight.phase() == BoltFlight.Phase.FLYING; tick++) {
            List<BoltFlight.Hit> hits = flight.step(world, null);
            for (BoltFlight.Hit hit : hits) {
                Contact contact = hit.contact();
                Kind kind = hit.last() ? Kind.STOP : contact.isEntity() ? Kind.PIERCE : Kind.BOUNCE;
                marks.add(new Mark(contact.point(), contact.normal(), kind));
                if (kind == Kind.BOUNCE) {
                    flight.steer(flight.velocity().multiply(bounceSpeedUp));
                }
            }
            points.add(flight.position());
        }
        return new Path(points, marks);
    }

    public enum Kind {
        BOUNCE, PIERCE, STOP
    }

    /** A point the flight touched; {@code normal} is the block face's, zero on a creature. */
    public record Mark(Vec3 at, Vec3 normal, Kind kind) {
    }

    public record Path(List<Vec3> points, List<Mark> marks) {
    }
}
