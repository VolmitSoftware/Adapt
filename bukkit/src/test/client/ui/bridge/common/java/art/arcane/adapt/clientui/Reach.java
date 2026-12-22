package art.arcane.adapt.clientui;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Plans an aimed hand movement as submovements. The primary lasts a Fitts-law time, {@code a + b log2(A / W + 1)} ms
 * with seeded spread, lands between {@code gainLow} and {@code gainHigh} of the way with a small sideways miss, and is
 * split in two above a seeded amplitude. After a reaction gap of 80 to 200 ms, zero to two corrections follow, each
 * smaller and slower than the one before; the last lands on the target. Units are degrees for the view and GUI units
 * for the pointer; time is client ticks.
 */
record Reach(double fittsA, double fittsB, double width, double fineWidth, double gainLow, double gainHigh, double splitLow,
             double splitHigh, boolean corrections, double bendLow, double bendHigh) {
    static final Reach LOOK = new Reach(100.0D, 62.0D, 4.0D, 1.0D, 0.90D, 1.06D, 100.0D, 140.0D, true, 0.02D, 0.07D);
    static final Reach LOOK_PURSUIT = new Reach(130.0D, 70.0D, 4.0D, 1.0D, 0.96D, 1.0D, 140.0D, 180.0D, true, 0.02D, 0.07D);
    static final Reach CATCH_UP = new Reach(90.0D, 55.0D, 3.0D, 1.0D, 0.82D, 1.04D, 1.0e9D, 1.0e9D, false, 0.02D, 0.07D);
    /** A hand on a mouse pad traces an arc: pointer strokes bow 5 to 12 percent of their length. */
    static final Reach POINTER = new Reach(85.0D, 78.0D, 16.0D, 8.0D, 0.98D, 1.016D, 1.0e9D, 1.0e9D, true, 0.05D, 0.12D);

    static final double MS_PER_TICK = 50.0D;
    static final double GAP_LOW = 1.6D;
    static final double GAP_HIGH = 4.0D;
    /** A residual under this share of the fine width is left alone: a hand does not correct what it cannot see. */
    static final double SETTLE_FRACTION = 0.35D;
    private static final double SPREAD = 0.12D;
    private static final double SLOWER = 0.8D;

    /**
     * Strokes from {@code from} to {@code to} starting at {@code now}. {@code primaryTicks} above 0 is a minimum for the
     * primary's duration (with up to 10 percent added), so a scenario can slow a turn; {@code maxSpeed} caps every stroke
     * in units per tick.
     */
    List<Stroke> plan(Stroke.Kind kind, double now, double fromA, double fromB, double toA, double toB, double primaryTicks,
                      double maxSpeed, RandomGenerator random) {
        List<Stroke> strokes = new ArrayList<>();
        double total = Math.hypot(toA - fromA, toB - fromB);
        if (total < 1.0e-6D) {
            return strokes;
        }
        double curA = fromA;
        double curB = fromB;
        double t = now;
        boolean split = total > splitLow + (splitHigh - splitLow) * random.nextDouble();
        int legs = split ? 2 : 1;
        double fraction = 0.55D + 0.17D * random.nextDouble();
        Stroke last = null;
        for (int leg = 0; leg < legs; leg++) {
            double goalA = leg == legs - 1 ? toA : fromA + (toA - fromA) * fraction;
            double goalB = leg == legs - 1 ? toB : fromB + (toB - fromB) * fraction;
            double legA = goalA - curA;
            double legB = goalB - curB;
            double amplitude = Math.hypot(legA, legB);
            double gain = gainLow + (gainHigh - gainLow) * random.nextDouble();
            double miss = clamp(random.nextGaussian() * 0.015D, -0.04D, 0.04D);
            double moveA = gain * legA - legB * miss;
            double moveB = gain * legB + legA * miss;
            double duration = fitts(amplitude, width, random);
            if (primaryTicks > 0.0D && legs == 1) {
                duration = Math.max(duration, primaryTicks * (1.0D + 0.1D * random.nextDouble()));
            }
            Stroke stroke = capped(shaped(kind, t, moveA, moveB, duration, random), maxSpeed);
            strokes.add(stroke);
            curA += moveA;
            curB += moveB;
            t = leg < legs - 1 ? stroke.start + (stroke.end() - stroke.start) * (0.7D + 0.25D * random.nextDouble()) : stroke.end();
            last = stroke;
        }
        if (!corrections) {
            return strokes;
        }
        double residual = Math.hypot(toA - curA, toB - curB);
        if (residual < SETTLE_FRACTION * fineWidth) {
            return strokes;
        }
        int count = residual < fineWidth * 1.5D || random.nextDouble() < 0.55D ? 1 : 2;
        for (int index = 1; index <= count; index++) {
            double start = last.end() + GAP_LOW + (GAP_HIGH - GAP_LOW) * random.nextDouble();
            double vecA = toA - curA;
            double vecB = toB - curB;
            double moveA = vecA;
            double moveB = vecB;
            if (index < count) {
                double gain = 0.75D + 0.37D * random.nextDouble();
                double miss = random.nextGaussian() * 0.08D;
                moveA = gain * vecA - vecB * miss;
                moveB = gain * vecB + vecA * miss;
            }
            double amplitude = Math.hypot(moveA, moveB);
            double duration = fitts(amplitude, fineWidth, random) * (1.0D + 0.25D * random.nextDouble());
            Stroke stroke = capped(shaped(kind, start, moveA, moveB, duration, random), maxSpeed);
            double limit = SLOWER * last.peakSpeed();
            while (stroke.peakSpeed() > limit) {
                stroke = stroke.stretched(1.08D);
            }
            strokes.add(stroke);
            curA += moveA;
            curB += moveB;
            last = stroke;
        }
        return strokes;
    }

    /** Fitts-law duration in ticks with seeded log-normal spread, clamped to 0.75 to 1.3 of the law. */
    double fitts(double amplitude, double targetWidth, RandomGenerator random) {
        double ms = fittsA + fittsB * Math.log(amplitude / targetWidth + 1.0D) / Math.log(2.0D);
        double spread = clamp(Math.exp(random.nextGaussian() * SPREAD), 0.75D, 1.3D);
        return ms * spread / MS_PER_TICK;
    }

    /**
     * A stroke with a seeded shape: warp 0.70 to 0.90 (speed peak at 31 to 45 percent), bend {@code bendLow} to
     * {@code bendHigh} to a seeded side, and one axis (seeded) starting 0.2 to 0.9 ticks after the other and running
     * 1.0 to 1.25 times as long.
     */
    Stroke shaped(Stroke.Kind kind, double start, double da, double db, double duration, RandomGenerator random) {
        double warp = 0.70D + 0.20D * random.nextDouble();
        double bend = (bendLow + (bendHigh - bendLow) * random.nextDouble()) * (random.nextBoolean() ? 1.0D : -1.0D);
        double lag = 0.2D + 0.7D * random.nextDouble();
        double ratio = 1.0D + 0.25D * random.nextDouble();
        boolean bLags = random.nextBoolean();
        double length = Math.max(0.5D, duration);
        double delayA = bLags ? 0.0D : lag;
        double delayB = bLags ? lag : 0.0D;
        double durationA = bLags ? length : length * ratio;
        double durationB = bLags ? length * ratio : length;
        return new Stroke(kind, start, da, db, delayA, durationA, delayB, durationB, warp, bend);
    }

    static Stroke capped(Stroke stroke, double maxSpeed) {
        Stroke result = stroke;
        while (result.peakSpeed() > maxSpeed) {
            result = result.stretched(1.06D);
        }
        return result;
    }

    static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }
}
