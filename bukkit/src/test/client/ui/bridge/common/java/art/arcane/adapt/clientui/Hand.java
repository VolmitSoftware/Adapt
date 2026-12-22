package art.arcane.adapt.clientui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A hand position on two axes as a base plus the strokes still running, superposed: a new stroke added while another
 * runs blends into it instead of restarting from rest. Output is quantised to whole counts of {@code quantum} from an
 * anchor, the way mouse counts reach the game, so a tiny move steps and a resting hand is exactly still.
 */
final class Hand {
    private final List<Stroke> strokes = new ArrayList<>();
    private double baseA;
    private double baseB;
    private double anchorA;
    private double anchorB;
    private double quantum;

    Hand(double quantum) {
        this.quantum = quantum;
    }

    void quantum(double quantum) {
        this.quantum = quantum;
    }

    double quantum() {
        return quantum;
    }

    /** Puts the hand at a position with nothing running, the count grid anchored there. */
    void place(double a, double b) {
        strokes.clear();
        baseA = a;
        baseB = b;
        anchorA = a;
        anchorB = b;
    }

    /** Something else moved the hand (a teleport, the server): everything shifts with it, grid included. */
    void shift(double da, double db) {
        baseA += da;
        baseB += db;
        anchorA += da;
        anchorB += db;
    }

    /** Continuous motion from a velocity, on the same count grid. */
    void drive(double da, double db) {
        baseA += da;
        baseB += db;
    }

    void add(Collection<Stroke> planned) {
        strokes.addAll(planned);
    }

    void add(Stroke stroke) {
        strokes.add(stroke);
    }

    /** Drops planned strokes of the kinds that have not started by {@code now}; running ones finish. */
    void dropPending(double now, Stroke.Kind... kinds) {
        strokes.removeIf(stroke -> stroke.start > now && matches(stroke, kinds));
    }

    /** Folds strokes that ended by {@code t} into the base. */
    void fold(double t) {
        strokes.removeIf(stroke -> {
            if (stroke.end() > t) {
                return false;
            }
            baseA += stroke.da;
            baseB += stroke.db;
            return true;
        });
    }

    boolean has(Stroke.Kind... kinds) {
        for (Stroke stroke : strokes) {
            if (matches(stroke, kinds)) {
                return true;
            }
        }
        return false;
    }

    /** The latest end among strokes of these kinds, or {@code fallback} when none runs. */
    double endTime(double fallback, Stroke.Kind... kinds) {
        double end = fallback;
        for (Stroke stroke : strokes) {
            if (matches(stroke, kinds)) {
                end = Math.max(end, stroke.end());
            }
        }
        return end;
    }

    /** Where the hand comes to rest once every stroke has run. */
    double[] end() {
        double a = baseA;
        double b = baseB;
        for (Stroke stroke : strokes) {
            a += stroke.da;
            b += stroke.db;
        }
        return new double[]{a, b};
    }

    /** The unquantised position at {@code t}. */
    double[] at(double t) {
        double a = baseA;
        double b = baseB;
        for (Stroke stroke : strokes) {
            double[] offset = stroke.offset(t);
            a += offset[0];
            b += offset[1];
        }
        return new double[]{a, b};
    }

    /** The position at {@code t} plus an extra displacement, in whole counts from the anchor. */
    double[] output(double t, double extraA, double extraB) {
        double[] raw = at(t);
        return new double[]{snap(raw[0] + extraA, anchorA), snap(raw[1] + extraB, anchorB)};
    }

    private double snap(double value, double anchor) {
        if (!(quantum > 0.0D)) {
            return value;
        }
        return anchor + quantum * Math.rint((value - anchor) / quantum);
    }

    private static boolean matches(Stroke stroke, Stroke.Kind[] kinds) {
        if (kinds.length == 0) {
            return true;
        }
        for (Stroke.Kind kind : kinds) {
            if (stroke.kind == kind) {
                return true;
            }
        }
        return false;
    }
}
