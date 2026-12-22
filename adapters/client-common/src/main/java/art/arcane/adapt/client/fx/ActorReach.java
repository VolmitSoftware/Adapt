package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Whether a cue played at a point, with no entity to follow, was played on a player: within the server's hand point
 * of their feet ({@link FxAnchors#hand}) plus their body's half width, and between the feet and the head.
 */
final class ActorReach {
    /** The server's hand point lies this far from the feet, level; the body's half width is added. */
    static final double REACH = Math.hypot(FxAnchors.HAND_SIDE, FxAnchors.HAND_FORWARD) + 0.3D;
    private static final double REACH_SQUARED = REACH * REACH;

    private ActorReach() {
    }

    static boolean near(Vec3 anchor, Vec3 feet, double height) {
        double dx = anchor.x() - feet.x();
        double dy = anchor.y() - feet.y();
        double dz = anchor.z() - feet.z();
        return (dx * dx) + (dz * dz) < REACH_SQUARED && dy > -0.5D && dy < height + 0.5D;
    }
}
