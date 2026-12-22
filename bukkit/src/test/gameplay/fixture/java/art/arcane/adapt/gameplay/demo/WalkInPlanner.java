package art.arcane.adapt.gameplay.demo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Picks where a walk-in mob spawns: on the line from the actor through the requested spot, at least a least distance
 * out, so it walks in from where the entry framed it. The recorder lets it go before the capture opens, so it is never
 * filmed standing still.
 */
public final class WalkInPlanner {
    /** How far from the line's spot the search for standable ground goes. */
    static final int SEARCH_RADIUS = 20;
    private static final int[] HEIGHT_STEPS = {0, -1, 1, -2, 2};
    private static final List<int[]> OFFSETS = offsets();

    private WalkInPlanner() {
    }

    /** The block a mob's feet stand in. */
    public record Spot(int x, int y, int z) {
    }

    @FunctionalInterface
    public interface Ground {
        boolean standable(int x, int y, int z);
    }

    /**
     * The requested spot pushed out from the actor along the actor's bearing to it until it is `least` blocks off; a
     * spot under the actor is pushed out along the actor's facing (Minecraft yaw).
     */
    public static Spot ahead(double actorX, double actorZ, float actorYaw, Spot requested, double least) {
        double dx = requested.x() + 0.5 - actorX;
        double dz = requested.z() + 0.5 - actorZ;
        double distance = Math.hypot(dx, dz);
        if (distance >= least) {
            return requested;
        }
        if (distance < 0.5) {
            double yaw = Math.toRadians(actorYaw);
            dx = -Math.sin(yaw);
            dz = Math.cos(yaw);
            distance = 1.0;
        }
        double scale = least / distance;
        return new Spot((int) Math.floor(actorX + dx * scale), requested.y(), (int) Math.floor(actorZ + dz * scale));
    }

    /** The spot when it is standable, else the nearest standable spot within `radius` blocks. */
    public static Optional<Spot> plan(Spot requested, Ground ground, int radius) {
        int limit = radius * radius;
        for (int[] offset : OFFSETS) {
            if (offset[0] * offset[0] + offset[1] * offset[1] > limit) {
                break;
            }
            int x = requested.x() + offset[0];
            int z = requested.z() + offset[1];
            for (int step : HEIGHT_STEPS) {
                int y = requested.y() + step;
                if (ground.standable(x, y, z)) {
                    return Optional.of(new Spot(x, y, z));
                }
            }
        }
        return Optional.empty();
    }

    /** The Minecraft yaw, in 0 to 360 degrees, of a mob at from looking toward to. */
    public static float facing(double fromX, double fromZ, double toX, double toZ) {
        double degrees = Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
        return (float) (((degrees % 360.0) + 360.0) % 360.0);
    }

    /** Every horizontal offset within SEARCH_RADIUS, nearest first, ties in a fixed order. */
    private static List<int[]> offsets() {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz <= SEARCH_RADIUS * SEARCH_RADIUS) {
                    offsets.add(new int[] {dx, dz});
                }
            }
        }
        offsets.sort(Comparator.comparingInt((int[] offset) -> offset[0] * offset[0] + offset[1] * offset[1])
                .thenComparingInt((int[] offset) -> offset[0])
                .thenComparingInt((int[] offset) -> offset[1]));
        return offsets;
    }
}
