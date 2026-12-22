package art.arcane.adapt.clientui;

/**
 * One submovement of a hand on two axes (yaw and pitch for the view, x and y for the pointer), as a function of time in
 * client ticks. Each axis follows a minimum-jerk curve on a warped clock, {@code s^warp} with warp below 1, so speed
 * rises fast, peaks at 30 to 45 percent of the duration and decays for longer. The axes start and end at their own
 * times, and the path bows sideways by {@code bend} times its length at the middle, each axis's share of the bow ending
 * with that axis.
 */
final class Stroke {
    enum Kind {
        /** Part of a commanded look or pointer move; the caller waits for these. */
        AIM,
        /** A pursuit's catch-up move toward a target that drifted out of the fovea. */
        CATCH,
        /** A shift of gaze to a point of interest and back. */
        GAZE,
        /** A small corrective flick of a resting hand. */
        IDLE
    }

    private static final int PEAK_SAMPLES = 240;

    final Kind kind;
    final double start;
    final double da;
    final double db;
    private final double delayA;
    private final double durationA;
    private final double delayB;
    private final double durationB;
    private final double warp;
    private final double bend;

    Stroke(Kind kind, double start, double da, double db, double delayA, double durationA, double delayB, double durationB,
           double warp, double bend) {
        if (!(durationA > 0.0D) || !(durationB > 0.0D)) {
            throw new IllegalArgumentException("A stroke needs positive axis durations, got " + durationA + " and " + durationB);
        }
        this.kind = kind;
        this.start = start;
        this.da = da;
        this.db = db;
        this.delayA = delayA;
        this.durationA = durationA;
        this.delayB = delayB;
        this.durationB = durationB;
        this.warp = warp;
        this.bend = bend;
    }

    double end() {
        return start + Math.max(delayA + durationA, delayB + durationB);
    }

    double amplitude() {
        return Math.hypot(da, db);
    }

    /** The same stroke slowed by {@code factor}: both axis durations and delays scale. */
    Stroke stretched(double factor) {
        return new Stroke(kind, start, da, db, delayA * factor, durationA * factor, delayB * factor, durationB * factor, warp, bend);
    }

    /** Displacement from the start position at time {@code t}: zero before the stroke, {da, db} after it. */
    double[] offset(double t) {
        double pa = progress((t - start - delayA) / durationA, warp);
        double pb = progress((t - start - delayB) / durationB, warp);
        return new double[]{da * pa - db * bend * Math.sin(Math.PI * pa), db * pb + da * bend * Math.sin(Math.PI * pb)};
    }

    /** Highest speed along the path in units per tick. */
    double peakSpeed() {
        double span = end() - start;
        double dt = span / PEAK_SAMPLES;
        double[] last = offset(start);
        double peak = 0.0D;
        for (int index = 1; index <= PEAK_SAMPLES; index++) {
            double[] next = offset(start + index * dt);
            peak = Math.max(peak, Math.hypot(next[0] - last[0], next[1] - last[1]) / dt);
            last = next;
        }
        return peak;
    }

    static double progress(double s, double warp) {
        if (s <= 0.0D) {
            return 0.0D;
        }
        if (s >= 1.0D) {
            return 1.0D;
        }
        return minimumJerk(Math.pow(s, warp));
    }

    static double minimumJerk(double s) {
        return s * s * s * (10.0D + s * (-15.0D + 6.0D * s));
    }
}
