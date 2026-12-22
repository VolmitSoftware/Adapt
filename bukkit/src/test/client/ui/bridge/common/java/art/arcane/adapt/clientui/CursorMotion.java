package art.arcane.adapt.clientui;

import java.util.random.RandomGenerator;

/**
 * The drawn pointer as a hand in GUI-scaled units, evaluated per frame. A move is a {@link Reach#POINTER} plan that
 * lands a seeded offset of up to {@code land} units from the target instead of dead centre; the hand then rests,
 * holding 0.12 to 0.33 s between small corrective nudges that stay within {@link #IDLE_BOUND} of where it landed.
 * Output is quantised to one screen pixel.
 */
final class CursorMotion {
    /** Default landing scatter for a move, inside an 18-unit slot. */
    static final double LAND = 2.5D;
    /** A click this close to the pointer happens where the pointer is, without another move. */
    static final double CLICK_REACH = 5.0D;
    static final double IDLE_BOUND = 2.0D;
    /** A resting hand on a mouse nudges it every 0.12 to 0.33 s; the menu gate fails a pointer still for 0.6 s. */
    private static final double HOLD_LOW = 2.5D;
    private static final double HOLD_HIGH = 6.5D;
    private static final double DWELL_LOW = 2.4D;
    private static final double DWELL_HIGH = 7.0D;

    private final Hand hand = new Hand(1.0D);
    private boolean placed;
    private double outX;
    private double outY;
    private double restX;
    private double restY;
    private double nextIdle = Double.NaN;
    private double landedAt = Double.NEGATIVE_INFINITY;
    private double dwell;

    void quantum(double quantum) {
        hand.quantum(quantum);
    }

    /** Puts the pointer at a point with nothing running (a screen opening centres it). */
    void place(double x, double y) {
        hand.place(x, y);
        placed = true;
        outX = x;
        outY = y;
        restX = x;
        restY = y;
        nextIdle = Double.NaN;
    }

    /** Follows a pointer position something else set. */
    void observe(double x, double y) {
        if (!placed || Math.abs(x - outX) > 1.0e-6D || Math.abs(y - outY) > 1.0e-6D) {
            place(x, y);
        }
    }

    /**
     * Plans a move toward (x, y) from where the pointer is heading, landing within {@code land} units of it. {@code ticks}
     * above 0 fixes the primary duration. Returns the ticks until it lands.
     */
    int move(double now, double x, double y, int ticks, double land, RandomGenerator random) {
        hand.dropPending(now, Stroke.Kind.AIM);
        double[] end = hand.end();
        double radius = land * Math.sqrt(0.1D + 0.9D * random.nextDouble());
        double angle = random.nextDouble() * 2.0D * Math.PI;
        double toX = x + radius * Math.cos(angle);
        double toY = y + radius * Math.sin(angle);
        hand.add(Reach.POINTER.plan(Stroke.Kind.AIM, now, end[0], end[1], toX, toY, ticks, Double.MAX_VALUE, random));
        restX = toX;
        restY = toY;
        landedAt = hand.endTime(now, Stroke.Kind.AIM);
        dwell = DWELL_LOW + (DWELL_HIGH - DWELL_LOW) * random.nextDouble();
        nextIdle = Double.NaN;
        return (int) Math.ceil(landedAt - now - 1.0e-9D);
    }

    boolean moving() {
        return hand.has(Stroke.Kind.AIM);
    }

    /** True once the pointer has rested on its last landing for the seeded 120 to 350 ms a hand waits before clicking. */
    boolean dwelled(double now) {
        return !moving() && now >= landedAt + dwell;
    }

    /** Where the pointer is now; {@code resting} lets the idle hand nudge it. */
    double[] evaluate(double now, boolean resting, RandomGenerator random) {
        hand.fold(now);
        if (resting && !moving()) {
            if (Double.isNaN(nextIdle)) {
                nextIdle = Math.max(now, landedAt) + hold(random);
            }
            if (now >= nextIdle && !hand.has(Stroke.Kind.IDLE)) {
                Stroke nudge = nudge(nextIdle, random);
                hand.add(nudge);
                nextIdle = nudge.end() + hold(random);
            }
        } else if (!resting) {
            nextIdle = Double.NaN;
        }
        double[] out = hand.output(now, 0.0D, 0.0D);
        outX = out[0];
        outY = out[1];
        return out;
    }

    /** A nudge of 1.25 to 2.5 units over 80 to 200 ms, back toward the landing point when it has wandered. */
    private Stroke nudge(double start, RandomGenerator random) {
        double size = 1.25D + 1.25D * random.nextDouble();
        double[] end = hand.end();
        double offX = restX - end[0];
        double offY = restY - end[1];
        double away = Math.hypot(offX, offY);
        double angle;
        if (away > 0.5D * IDLE_BOUND) {
            angle = Math.atan2(offY, offX) + random.nextGaussian() * 0.5D;
            size = Math.min(size, away + 0.75D * random.nextDouble());
        } else {
            angle = random.nextDouble() * 2.0D * Math.PI;
            size = Math.min(size, IDLE_BOUND);
        }
        double duration = Reach.clamp(1.6D + 2.4D * size / 2.5D + random.nextGaussian() * 0.3D, 1.6D, 4.0D);
        return Reach.POINTER.shaped(Stroke.Kind.IDLE, start, size * Math.cos(angle), size * Math.sin(angle), duration, random);
    }

    private static double hold(RandomGenerator random) {
        return HOLD_LOW + (HOLD_HIGH - HOLD_LOW) * random.nextDouble();
    }
}
