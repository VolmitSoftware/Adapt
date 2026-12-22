package art.arcane.adapt.clientui;

import java.util.Locale;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

/**
 * Seeded view motion for the hidden client as a continuous function of time, evaluated on every rendered frame and at
 * every tick the way mouse input reaches the player. Looks are {@link Reach} plans of superposed {@link Stroke}s; a
 * track is under-gain smooth pursuit with catch-up moves; a resting view holds still, then makes small corrective
 * flicks or slow re-aims, settles after every move it lands, keeps a subject it is watching near the middle and, when
 * the scenario names points of interest, now and then looks at one and back. A filming camera ({@link #film}) is an
 * operator following a framing point: a lagged pursuit that reframes once the point leaves a soft deadzone, catches up
 * with a small framing error when it falls far behind, and never rests. The player's output is quantised to mouse
 * counts at the seeded sensitivity; a camera's is not. Pursuit and idle scheduling run on a fixed clock of {@link #SUBSTEPS} steps
 * per tick, so the same seed and the same commands on the same ticks give the same motion whatever the frame rate.
 * Angles are degrees in Minecraft's convention (yaw 0 faces +z, positive pitch looks down); time is client ticks.
 */
final class ViewMotion {
    static final int SUBSTEPS = 12;
    static final double SUBSTEP = 1.0D / SUBSTEPS;
    /** Peak turn speed, 480 deg/s. */
    static final double MAX_SPEED = 24.0D;
    /** Peak turn speed inside a calm window, 100 deg/s: the beat layer's payoff speed, under the clip gate's 120 deg/s. */
    static final double CALM_SPEED = 5.0D;
    static final double CLICK_QUIET = 6.0D;
    static final double DEFAULT_AMPLITUDE = 1.2D;
    static final double DEFAULT_SENSITIVITY = 0.5D;
    static final double DEFAULT_GAZE = 0.22D;
    /** A track that starts further than this off its target first turns onto it like a look, then pursues. */
    static final double ACQUIRE_DEGREES = 6.0D;
    /** The longest a drifting view holds still before its next flick, 0.6 s; a flick's first count shows a frame or two later. */
    static final double STILL_CAP = 12.0D;
    private static final double HOLD_LOW = 4.0D;
    private static final double HOLD_HIGH = 10.0D;
    /** A landed move or glance settles with a small correction this soon: a wrist correcting what it just did. */
    private static final double SETTLE_GAP_LOW = 1.6D;
    private static final double SETTLE_GAP_HIGH = 4.0D;
    private static final double SETTLE_LOW = 0.15D;
    private static final double SETTLE_HIGH = 0.7D;
    /** A resting hand's idle beat is a slow re-aim of 1 to 2.6 deg over 0.25 to 0.7 s this often, a flick otherwise. */
    private static final double REAIM_CHANCE = 0.5D;
    private static final double REAIM_LOW = 1.0D;
    private static final double REAIM_HIGH = 2.6D;
    private static final double REAIM_TICKS_LOW = 5.0D;
    private static final double REAIM_TICKS_HIGH = 14.0D;
    /** An idle stroke moves at least this many counts a frame on average, so a slow move never steps one count at a time. */
    private static final double COUNTS_PER_FRAME = 0.6D;
    /** A watched subject that drifts this far off the resting aim (seeded per take) is re-aimed onto after a reaction gap. */
    private static final double FOCUS_LOW = 1.0D;
    private static final double FOCUS_HIGH = 2.2D;
    private static final double FOCUS_REACTION_LOW = 1.6D;
    private static final double FOCUS_REACTION_HIGH = 4.0D;
    /** A subject further than this from the resting aim is not being watched; the player looks at something else. */
    private static final double FOCUS_MAX = 14.0D;
    /** In this many ticks before the capture's planned end, nothing larger than a flick or a settle starts. */
    static final double CLOSING_QUIET = 12.0D;
    private static final double WALK_HOLD_LOW = 2.4D;
    private static final double WALK_HOLD_HIGH = 7.0D;
    private static final double GAZE_GAP = 30.0D;
    private static final double GAZE_DWELL_LOW = 10.0D;
    private static final double GAZE_DWELL_HIGH = 28.0D;
    /** A resting player glances at things near where they look; a point further round than this is not a glance. */
    static final double GAZE_MAX = 35.0D;
    /** A glance comes back near where it left, not onto it: 0.3 to 1.2 deg off, which becomes the new resting aim. */
    private static final double RETURN_MISS_LOW = 0.3D;
    private static final double RETURN_MISS_HIGH = 1.2D;
    /** The first idle move after a reseed comes this soon, so a clip never opens on a frozen frame. */
    private static final double FIRST_HOLD_LOW = 0.5D;
    private static final double FIRST_HOLD_HIGH = 4.0D;
    /** At the capture's first tick the next idle move is this close, so a clip never opens on frozen frames. */
    private static final double OPENING_LOW = 0.0D;
    private static final double OPENING_HIGH = 0.6D;
    /** Micro-corrections of a resting hand, before the drift amplitude scale: 0.3 to 1.5 deg. */
    static final double MICRO_LOW = 0.3D;
    static final double MICRO_HIGH = 1.5D;
    /** While walking the hand steers: yaw-heavy corrections this much larger than a resting hand's. */
    private static final double WALK_SCALE = 1.6D;
    /**
     * A filming camera never rests: its aim wanders as a critically damped spring driven by noise (no period, no
     * holds), about 0.8 deg round the framing and 1.5 deg/s on average.
     */
    private static final double CAMERA_TAU = 5.0D;
    private static final double CAMERA_SPRING = 0.14D;
    private static final double CAMERA_NOISE = 0.08D;
    private static final double CAMERA_PITCH_SHARE = 0.7D;
    /** A held camera also trembles: a fast noise-driven velocity of about 0.12 deg/tick that fades over 0.6 ticks. */
    private static final double TREMOR_TAU = 0.6D;
    private static final double TREMOR_NOISE = 0.063D;
    /** The operator re-judges the pan speed every 2 to 6 ticks to a gain of 0.6 to 1.05 and eases onto it. */
    private static final double FILM_GAIN_LOW = 0.6D;
    private static final double FILM_GAIN_HIGH = 1.05D;
    private static final double FILM_GAIN_EVERY_LOW = 2.0D;
    private static final double FILM_GAIN_EVERY_HIGH = 6.0D;
    private static final double FILM_GAIN_EASE = 1.2D;
    /** The operator's hand speed wavers around its intent: a relative wobble with this spread and correlation time (ticks). */
    private static final double FILM_WOBBLE = 0.2D;
    private static final double FILM_WOBBLE_TAU = 0.8D;
    /** A reframe runs until the framing point is within this share of the deadzone, then the operator rests again. */
    private static final double FILM_REST_SHARE = 0.35D;
    /**
     * The camera operator: perceives the framing point with a lag of half the film lag, reframes once it is further
     * than a seeded 1.5 to 3 deg deadzone off at a rate of one over 8 to 16 ticks, picks up speed over 2 to 4 ticks and
     * catches up with a move that misses by 0.5 to 2 deg past 6.5 to 10 deg behind.
     */
    private static final double FILM_DEADZONE_LOW = 1.5D;
    private static final double FILM_DEADZONE_HIGH = 3.0D;
    private static final double FILM_REFRAME_LOW = 8.0D;
    private static final double FILM_REFRAME_HIGH = 16.0D;
    private static final double FILM_SPEED_UP_LOW = 2.0D;
    private static final double FILM_SPEED_UP_HIGH = 4.0D;
    private static final double FILM_CATCH_LOW = 6.5D;
    private static final double FILM_CATCH_HIGH = 10.0D;
    private static final double FILM_MISS_LOW = 0.5D;
    private static final double FILM_MISS_HIGH = 2.0D;
    private static final double TARGET_FILTER = 1.5D;
    private static final double COAST = 1.5D;
    private static final long MAX_CATCH_UP = 40L * SUBSTEPS;

    enum Style {
        SACCADE, PURSUIT, INSTANT;

        static Style of(String name) {
            try {
                return valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("style must be saccade, pursuit or instant");
            }
        }
    }

    private SplittableRandom keys = new SplittableRandom(0L);
    private SplittableRandom turns = new SplittableRandom(1L);
    private SplittableRandom idle = new SplittableRandom(2L);
    private SplittableRandom pointer = new SplittableRandom(3L);
    private final Hand hand = new Hand(quantum(DEFAULT_SENSITIVITY));
    private boolean placed;
    private double outYaw;
    private double outPitch;
    private boolean started;
    private long clock;
    private double[] lastTarget;
    private double lastTargetTime = Double.NaN;
    private boolean drift = true;
    private double amplitude = DEFAULT_AMPLITUDE;
    private double gazeChance = DEFAULT_GAZE;
    private double quietUntil = Double.NEGATIVE_INFINITY;
    private double calmUntil = Double.NEGATIVE_INFINITY;
    private double nextIdle = Double.NaN;
    private double stillSince;
    private boolean wasMoving;
    private boolean homeSet;
    private double homeYaw;
    private double homePitch;
    private boolean aimed;
    private double aimYaw;
    private double aimPitch;
    private Pursuit pursuit;
    private double coastYaw;
    private double coastPitch;
    private double lastGaze = Double.NEGATIVE_INFINITY;
    private double gazeReturnAt = Double.NaN;
    private double[] gazePoint;
    private boolean camera;
    private boolean fresh = true;
    private double cameraYaw;
    private double cameraPitch;
    private double tremorYaw;
    private double tremorPitch;
    private double quantum = quantum(DEFAULT_SENSITIVITY);
    private boolean settlePending;
    private boolean openingFlick;
    /** Mouse counts the opening flick spans at least, so its first count shows inside a tick of the start. */
    private static final double OPENING_COUNTS = 6.0D;
    private double lastMoveYaw;
    private double lastMovePitch;
    private double focusThreshold = FOCUS_LOW;
    private double focusSince = Double.NaN;
    private double focusReaction = FOCUS_REACTION_LOW;
    private double closingAt = Double.POSITIVE_INFINITY;

    /** Degrees per mouse count at a sensitivity from 0 to 1, as the game turns the player: 0.15 x (0.6 s + 0.2)^3 x 8. */
    static double quantum(double sensitivity) {
        double d = sensitivity * 0.6D + 0.2D;
        return 0.15D * d * d * d * 8.0D;
    }

    /** Reseeds every noise source from one seed: key timing, turns, idle and the pointer each get their own stream. */
    void reseed(long seed, double sensitivity) {
        SplittableRandom root = new SplittableRandom(seed);
        keys = root.split();
        turns = root.split();
        idle = root.split();
        pointer = root.split();
        quantum = quantum(sensitivity);
        hand.quantum(quantum);
        drift = true;
        amplitude = DEFAULT_AMPLITUDE;
        gazeChance = DEFAULT_GAZE;
        quietUntil = Double.NEGATIVE_INFINITY;
        calmUntil = Double.NEGATIVE_INFINITY;
        nextIdle = Double.NaN;
        lastGaze = Double.NEGATIVE_INFINITY;
        gazeReturnAt = Double.NaN;
        gazePoint = null;
        camera = false;
        fresh = true;
        cameraYaw = 0.0D;
        cameraPitch = 0.0D;
        settlePending = false;
        focusThreshold = FOCUS_LOW + (FOCUS_HIGH - FOCUS_LOW) * idle.nextDouble();
        focusReaction = FOCUS_REACTION_LOW + (FOCUS_REACTION_HIGH - FOCUS_REACTION_LOW) * idle.nextDouble();
        focusSince = Double.NaN;
        closingAt = Double.POSITIVE_INFINITY;
    }

    /** The capture starts now: the next idle move comes within a tenth of a second, so the clip opens on a live view. */
    void opening(double now) {
        closingAt = Double.POSITIVE_INFINITY;
        if (!drift || camera) {
            return;
        }
        double soon = now + OPENING_LOW + (OPENING_HIGH - OPENING_LOW) * idle.nextDouble();
        nextIdle = Double.isNaN(nextIdle) ? soon : Math.min(nextIdle, soon);
        fresh = false;
        openingFlick = true;
    }

    /** The capture ends at {@code end}: in its last {@link #CLOSING_QUIET} ticks only flicks and settles start. */
    void closing(double end) {
        closingAt = end;
    }

    /** The pointer's own stream, so pointer moves never shift the view's draws. */
    RandomGenerator pointerRandom() {
        return pointer;
    }

    /** Ticks a key press or release lands after the command: 0 to 2. */
    int keyOffset() {
        return keys.nextInt(3);
    }

    /** Ticks sprint follows forward when both go down together: 3 to 6. */
    int sprintDelay() {
        return 3 + keys.nextInt(4);
    }

    /** Ticks a click holds its button: 1 to 3. */
    int clickHold() {
        return 1 + keys.nextInt(3);
    }

    void clicked(double now) {
        quietUntil = now + CLICK_QUIET;
    }

    /**
     * Idle on or off, at {@code amplitude} degrees, with {@code gaze} the chance per idle beat of a glance at a point of
     * interest (the caller passes their angles to {@link #evaluate}); {@code calm} ticks from now cap every turn at
     * {@link #CALM_SPEED} and stop gaze shifts.
     */
    void drift(double now, boolean on, double amplitude, double gaze, double calm) {
        drift(now, on, amplitude, gaze, calm, camera);
    }

    /** As {@link #drift(double, boolean, double, double, double)}; {@code camera} makes the idle a filming camera's wander. */
    void drift(double now, boolean on, double amplitude, double gaze, double calm, boolean camera) {
        this.camera = camera;
        hand.quantum(camera ? 0.0D : quantum);
        drift = on;
        this.amplitude = amplitude;
        gazeChance = gaze;
        if (calm > 0.0D) {
            calmUntil = now + calm;
        }
        if (!on) {
            nextIdle = Double.NaN;
            gazeReturnAt = Double.NaN;
        }
    }

    /** Takes the player's current view as the hand position, or follows a change something else made to it. */
    void observe(double yaw, double pitch) {
        if (!placed) {
            place(yaw, pitch);
            return;
        }
        double dYaw = yaw - outYaw;
        double dPitch = pitch - outPitch;
        if (Math.abs(dYaw) > 1.0e-4D || Math.abs(dPitch) > 1.0e-4D) {
            // A teleport or the server turning the player moves the whole hand: its strokes, the aim and the home it rests on.
            hand.shift(dYaw, dPitch);
            aimYaw += dYaw;
            aimPitch = clampPitch(aimPitch + dPitch);
            homeYaw += dYaw;
            homePitch = clampPitch(homePitch + dPitch);
            outYaw = yaw;
            outPitch = pitch;
        }
    }

    private void place(double yaw, double pitch) {
        hand.place(yaw, pitch);
        placed = true;
        outYaw = (float) yaw;
        outPitch = (float) pitch;
    }

    /**
     * Starts a look from where the view is heading toward the target plus a seeded miss inside {@code aimError} degrees.
     * A look sent while another runs blends into it. {@code ticks} above 0 is a minimum primary duration; {@code size} is
     * the target's angular diameter for Fitts' law (0 for the default); {@code maxSpeed} in deg per tick caps it. Returns the ticks until the last
     * correction lands, 0 for an instant look, which the caller applies from {@link #aimYaw()}.
     */
    int look(double now, double toYaw, double toPitch, int ticks, Style style, double aimError, double size, double maxSpeed) {
        if (pursuit != null) {
            coastYaw = pursuit.velocityYaw;
            coastPitch = pursuit.velocityPitch;
            pursuit = null;
        }
        hand.dropPending(now, Stroke.Kind.AIM, Stroke.Kind.GAZE, Stroke.Kind.CATCH);
        gazeReturnAt = Double.NaN;
        if (aimError > 0.0D) {
            double radius = aimError * Math.sqrt(turns.nextDouble());
            double angle = turns.nextDouble() * 2.0D * Math.PI;
            toYaw += radius * Math.cos(angle);
            toPitch += radius * Math.sin(angle);
        }
        double[] end = hand.end();
        aimed = true;
        aimYaw = end[0] + wrap(toYaw - end[0]);
        aimPitch = clampPitch(toPitch);
        lastMoveYaw = aimYaw - end[0];
        lastMovePitch = aimPitch - end[1];
        homeSet = true;
        homeYaw = aimYaw;
        homePitch = aimPitch;
        if (style == Style.INSTANT) {
            place(aimYaw, aimPitch);
            return 0;
        }
        Reach base = style == Style.SACCADE ? Reach.LOOK : Reach.LOOK_PURSUIT;
        Reach reach = size > 0.0D ? new Reach(base.fittsA(), base.fittsB(), size, Math.min(base.fineWidth(), size), base.gainLow(),
                base.gainHigh(), base.splitLow(), base.splitHigh(), base.corrections(), base.bendLow(), base.bendHigh()) : base;
        hand.add(reach.plan(Stroke.Kind.AIM, now, end[0], end[1], aimYaw, aimPitch, ticks, speedCap(now, maxSpeed), turns));
        return (int) Math.ceil(hand.endTime(now, Stroke.Kind.AIM) - now - 1.0e-9D);
    }

    /**
     * Pursues the target the caller passes to {@link #evaluate} for {@code ticks}; 0 cancels. {@code lag} in ticks sets
     * how slowly the pursuit picks up speed and how far the target may drift before a catch-up. A track sent while one
     * runs keeps its motion, so a camera that re-aims every few ticks moves as one pursuit.
     */
    void track(double now, int ticks, int lag, double maxSpeed) {
        follow(now, ticks, lag, maxSpeed, false);
    }

    /**
     * Films the framing point the caller passes to {@link #evaluate} as {@code target} for {@code ticks}, the way a
     * person holding a camera follows it (see the class comment); 0 stops. A film sent while one runs keeps its motion.
     */
    void film(double now, int ticks, int lag, double maxSpeed) {
        follow(now, ticks, lag, maxSpeed, true);
    }

    private void follow(double now, int ticks, int lag, double maxSpeed, boolean operator) {
        if (ticks <= 0) {
            if (pursuit != null) {
                coastYaw = pursuit.velocityYaw;
                coastPitch = pursuit.velocityPitch;
            }
            pursuit = null;
            return;
        }
        int safeLag = Math.max(1, lag);
        if (pursuit != null && pursuit.operator == operator) {
            pursuit.extend(ticks, safeLag, maxSpeed);
            return;
        }
        hand.dropPending(now, Stroke.Kind.AIM, Stroke.Kind.GAZE);
        gazeReturnAt = Double.NaN;
        pursuit = operator ? Pursuit.operator(ticks, safeLag, maxSpeed, turns) : new Pursuit(ticks, safeLag, maxSpeed, turns);
        pursuit.velocityYaw = coastYaw;
        pursuit.velocityPitch = coastPitch;
        coastYaw = 0.0D;
        coastPitch = 0.0D;
    }

    /**
     * The view at time {@code now}: runs the fixed clock up to it and returns {yaw, pitch} in whole mouse counts.
     * {@code yaw} and {@code pitch} are the player's view as the game holds it, {@code target} the track aim or null,
     * {@code interest} the points of interest or null, {@code focus} the subject the player is watching or null.
     */
    double[] evaluate(double now, double yaw, double pitch, double[] target, double[][] interest, double[] focus, boolean walking,
                      boolean screenOpen) {
        observe(yaw, pitch);
        long goal = (long) Math.floor(now * SUBSTEPS + 1.0e-6D);
        if (!started) {
            started = true;
            clock = goal;
            stillSince = goal * SUBSTEP;
        }
        if (goal - clock > MAX_CATCH_UP) {
            clock = goal - MAX_CATCH_UP;
        }
        double time = Math.max(now, clock * SUBSTEP);
        double[] previous = lastTarget;
        double previousTime = lastTargetTime;
        while (clock < goal) {
            clock++;
            double t = clock * SUBSTEP;
            substep(t, between(previous, previousTime, target, time, t), interest, focus, walking, screenOpen);
        }
        if (target != null) {
            lastTarget = target.clone();
            lastTargetTime = time;
        } else {
            lastTarget = null;
            lastTargetTime = Double.NaN;
        }
        double ahead = time - clock * SUBSTEP;
        double extraYaw = pursuit != null ? pursuit.velocityYaw * ahead : coastYaw * ahead;
        double extraPitch = pursuit != null ? pursuit.velocityPitch * ahead : coastPitch * ahead;
        double[] out = hand.output(time, extraYaw, extraPitch);
        out[1] = clampPitch(out[1]);
        outYaw = (float) out[0];
        outPitch = (float) out[1];
        return new double[]{outYaw, outPitch};
    }

    private static double[] between(double[] from, double fromTime, double[] to, double toTime, double t) {
        if (to == null || from == null || Double.isNaN(fromTime) || toTime <= fromTime) {
            return to;
        }
        double share = Math.max(0.0D, Math.min(1.0D, (t - fromTime) / (toTime - fromTime)));
        return new double[]{from[0] + wrap(to[0] - from[0]) * share, from[1] + (to[1] - from[1]) * share};
    }

    private void substep(double t, double[] target, double[][] interest, double[] focus, boolean walking, boolean screenOpen) {
        hand.fold(t);
        if (pursuit != null) {
            pursue(t, target);
        } else if (coastYaw != 0.0D || coastPitch != 0.0D) {
            hand.drive(coastYaw * SUBSTEP, coastPitch * SUBSTEP);
            double decay = Math.exp(-SUBSTEP / COAST);
            coastYaw *= decay;
            coastPitch *= decay;
            if (Math.hypot(coastYaw, coastPitch) < 1.0e-3D) {
                coastYaw = 0.0D;
                coastPitch = 0.0D;
            }
        }
        if (camera) {
            wander(t, screenOpen);
        }
        boolean moving = hand.has() || pursuit != null || coastYaw != 0.0D || coastPitch != 0.0D;
        if (wasMoving && !moving) {
            stillSince = t;
        }
        wasMoving = moving;
        rest(t, interest, focus, walking, screenOpen);
    }

    private void pursue(double t, double[] target) {
        Pursuit run = pursuit;
        run.remaining -= SUBSTEP;
        if (target != null) {
            double[] view = hand.at(t);
            double targetYaw = view[0] + wrap(target[0] - view[0]);
            double targetPitch = clampPitch(target[1]);
            if (run.fresh) {
                run.fresh = false;
                run.lastYaw = targetYaw;
                run.lastPitch = targetPitch;
                run.seenYaw = targetYaw;
                run.seenPitch = targetPitch;
                double[] end = hand.end();
                if (!run.operator && Math.hypot(targetYaw - end[0], targetPitch - end[1]) > ACQUIRE_DEGREES) {
                    hand.add(Reach.LOOK.plan(Stroke.Kind.AIM, t, end[0], end[1], targetYaw, targetPitch, 0, speedCap(t, run.maxSpeed), turns));
                    run.nextCatch = hand.endTime(t, Stroke.Kind.AIM) + run.refractory;
                }
            }
            targetYaw = run.lastYaw + wrap(targetYaw - run.lastYaw);
            if (run.operator) {
                operate(t, run, view, targetYaw, targetPitch);
                run.wobble += -run.wobble * SUBSTEP / FILM_WOBBLE_TAU
                        + FILM_WOBBLE * Math.sqrt(2.0D * SUBSTEP / FILM_WOBBLE_TAU) * turns.nextGaussian();
                double sway = 1.0D + run.wobble;
                hand.drive(run.velocityYaw * sway * SUBSTEP, run.velocityPitch * sway * SUBSTEP);
                if (run.remaining <= 0.0D) {
                    coastYaw = run.velocityYaw;
                    coastPitch = run.velocityPitch;
                    pursuit = null;
                }
                return;
            }
            double share = SUBSTEP / TARGET_FILTER;
            run.targetVelocityYaw += ((targetYaw - run.lastYaw) / SUBSTEP - run.targetVelocityYaw) * share;
            run.targetVelocityPitch += ((targetPitch - run.lastPitch) / SUBSTEP - run.targetVelocityPitch) * share;
            run.lastYaw = targetYaw;
            run.lastPitch = targetPitch;
            run.gain = Reach.clamp(run.gain + turns.nextGaussian() * 0.004D, 0.62D, 0.97D);
            double follow = SUBSTEP / run.tau;
            run.velocityYaw += (run.gain * run.targetVelocityYaw - run.velocityYaw) * follow;
            run.velocityPitch += (run.gain * run.targetVelocityPitch - run.velocityPitch) * follow;
            double speed = Math.hypot(run.velocityYaw, run.velocityPitch);
            double cap = speedCap(t, run.maxSpeed);
            if (speed > cap) {
                run.velocityYaw *= cap / speed;
                run.velocityPitch *= cap / speed;
            }
            if (!hand.has(Stroke.Kind.AIM, Stroke.Kind.CATCH) && t >= run.nextCatch) {
                double reaction = 1.0D + 1.4D * turns.nextDouble();
                double[] end = hand.end();
                double lead = reaction + 2.0D;
                double errorYaw = targetYaw + run.targetVelocityYaw * lead - (end[0] + run.velocityYaw * lead);
                double errorPitch = clampPitch(targetPitch + run.targetVelocityPitch * lead) - (end[1] + run.velocityPitch * lead);
                if (Math.hypot(errorYaw, errorPitch) > run.threshold) {
                    hand.add(Reach.CATCH_UP.plan(Stroke.Kind.CATCH, t + reaction, end[0], end[1], end[0] + errorYaw, end[1] + errorPitch,
                            0, cap, turns));
                    run.nextCatch = hand.endTime(t, Stroke.Kind.CATCH) + run.refractory;
                }
            }
            aimed = true;
            aimYaw = targetYaw;
            aimPitch = targetPitch;
        } else {
            double decay = Math.exp(-SUBSTEP / COAST);
            run.velocityYaw *= decay;
            run.velocityPitch *= decay;
        }
        hand.drive(run.velocityYaw * SUBSTEP, run.velocityPitch * SUBSTEP);
        if (run.remaining <= 0.0D) {
            coastYaw = run.velocityYaw;
            coastPitch = run.velocityPitch;
            pursuit = null;
        }
    }

    /**
     * One operator step: the perceived framing point lags the real one; the camera's velocity picks up the point's
     * velocity at the seeded gain plus a pull back toward it once it is outside the soft deadzone; far behind, a
     * catch-up move lands near it with a small framing error that the pull then corrects.
     */
    private void operate(double t, Pursuit run, double[] view, double targetYaw, double targetPitch) {
        double share = SUBSTEP / TARGET_FILTER;
        run.targetVelocityYaw += ((targetYaw - run.lastYaw) / SUBSTEP - run.targetVelocityYaw) * share;
        run.targetVelocityPitch += ((targetPitch - run.lastPitch) / SUBSTEP - run.targetVelocityPitch) * share;
        run.lastYaw = targetYaw;
        run.lastPitch = targetPitch;
        double perceive = SUBSTEP / run.perceive;
        run.seenYaw += wrap(targetYaw - run.seenYaw) * perceive;
        run.seenPitch += (targetPitch - run.seenPitch) * perceive;
        if (t >= run.nextGain) {
            run.gainTarget = FILM_GAIN_LOW + (FILM_GAIN_HIGH - FILM_GAIN_LOW) * turns.nextDouble();
            run.nextGain = t + FILM_GAIN_EVERY_LOW + (FILM_GAIN_EVERY_HIGH - FILM_GAIN_EVERY_LOW) * turns.nextDouble();
        }
        run.gain += (run.gainTarget - run.gain) * SUBSTEP / FILM_GAIN_EASE;
        double errorYaw = wrap(run.seenYaw - view[0]);
        double errorPitch = run.seenPitch - view[1];
        double error = Math.hypot(errorYaw, errorPitch);
        if (error > run.threshold) {
            run.engaged = true;
        } else if (error < FILM_REST_SHARE * run.threshold) {
            run.engaged = false;
        }
        double pull = run.engaged ? 1.0D / run.reframe : 0.0D;
        double wantYaw = run.gain * run.targetVelocityYaw + pull * errorYaw;
        double wantPitch = run.gain * run.targetVelocityPitch + pull * errorPitch;
        double follow = SUBSTEP / run.tau;
        run.velocityYaw += (wantYaw - run.velocityYaw) * follow;
        run.velocityPitch += (wantPitch - run.velocityPitch) * follow;
        double speed = Math.hypot(run.velocityYaw, run.velocityPitch);
        double cap = speedCap(t, run.maxSpeed);
        if (speed > cap) {
            run.velocityYaw *= cap / speed;
            run.velocityPitch *= cap / speed;
        }
        if (error > run.catchAt && !hand.has(Stroke.Kind.AIM, Stroke.Kind.CATCH) && t >= run.nextCatch) {
            double reaction = 1.0D + 1.4D * turns.nextDouble();
            double[] end = hand.end();
            double miss = FILM_MISS_LOW + (FILM_MISS_HIGH - FILM_MISS_LOW) * turns.nextDouble();
            double angle = turns.nextDouble() * 2.0D * Math.PI;
            double lead = reaction + 2.0D;
            double toYaw = end[0] + wrap(run.seenYaw + run.targetVelocityYaw * lead - end[0]) + miss * Math.cos(angle);
            double toPitch = clampPitch(run.seenPitch + run.targetVelocityPitch * lead + miss * Math.sin(angle));
            hand.add(Reach.CATCH_UP.plan(Stroke.Kind.CATCH, t + reaction, end[0], end[1], toYaw, toPitch, 0, cap, turns));
            run.nextCatch = hand.endTime(t, Stroke.Kind.CATCH) + run.refractory;
        }
        aimed = true;
        aimYaw = targetYaw;
        aimPitch = targetPitch;
    }

    /**
     * The filming camera's aim between framing moves: a noise-driven, critically damped pull toward the home aim (or the
     * pursuit's aim), so the picture is never pixel-still and never sways on a period.
     */
    private void wander(double t, boolean screenOpen) {
        if (!drift || screenOpen) {
            cameraYaw = 0.0D;
            cameraPitch = 0.0D;
            tremorYaw = 0.0D;
            tremorPitch = 0.0D;
            return;
        }
        if (!homeSet) {
            // A camera nobody has aimed yet rests on where it was placed; without a home the wander would random-walk away.
            double[] placedAt = hand.end();
            homeYaw = placedAt[0];
            homePitch = placedAt[1];
            homeSet = true;
        }
        double scale = amplitude / DEFAULT_AMPLITUDE;
        double[] at = hand.at(t);
        double[] centre = pursuit != null ? hand.end() : new double[]{homeYaw, homePitch};
        double offYaw = wrap(at[0] - centre[0]);
        double offPitch = at[1] - centre[1];
        if (hand.has(Stroke.Kind.AIM, Stroke.Kind.CATCH) || pursuit != null) {
            offYaw = 0.0D;
            offPitch = 0.0D;
        }
        double noise = CAMERA_NOISE * scale * Math.sqrt(SUBSTEP);
        double spring = CAMERA_SPRING * CAMERA_SPRING;
        cameraYaw += (-cameraYaw / CAMERA_TAU - spring * offYaw) * SUBSTEP + noise * idle.nextGaussian();
        cameraPitch += (-cameraPitch / CAMERA_TAU - spring * offPitch) * SUBSTEP + noise * CAMERA_PITCH_SHARE * idle.nextGaussian();
        double shake = TREMOR_NOISE * scale;
        tremorYaw += -tremorYaw / TREMOR_TAU * SUBSTEP + shake * idle.nextGaussian();
        tremorPitch += -tremorPitch / TREMOR_TAU * SUBSTEP + shake * CAMERA_PITCH_SHARE * idle.nextGaussian();
        hand.drive((cameraYaw + tremorYaw) * SUBSTEP, (cameraPitch + tremorPitch) * SUBSTEP);
    }

    /**
     * The resting hand: holds, then flicks or slow re-aims around the home aim; a small settle after every landed move;
     * a re-aim onto a watched subject that drifted off; gaze shifts to points of interest and back.
     */
    private void rest(double t, double[][] interest, double[] focus, boolean walking, boolean screenOpen) {
        boolean busy = hand.has(Stroke.Kind.AIM, Stroke.Kind.GAZE);
        if (camera || !drift || screenOpen || busy) {
            settlePending |= busy && drift && !camera && !screenOpen;
            nextIdle = Double.NaN;
            return;
        }
        if (Double.isNaN(nextIdle)) {
            if (fresh) {
                nextIdle = t + FIRST_HOLD_LOW + (FIRST_HOLD_HIGH - FIRST_HOLD_LOW) * idle.nextDouble();
            } else if (settlePending) {
                nextIdle = t + SETTLE_GAP_LOW + (SETTLE_GAP_HIGH - SETTLE_GAP_LOW) * idle.nextDouble();
            } else {
                nextIdle = t + hold(walking);
            }
            fresh = false;
        }
        if (t < quietUntil) {
            nextIdle = Math.max(nextIdle, quietUntil);
        }
        if (!wasMoving) {
            nextIdle = Math.min(nextIdle, stillSince + STILL_CAP);
        }
        double[] end = hand.end();
        if (!homeSet) {
            homeSet = true;
            homeYaw = end[0];
            homePitch = end[1];
        }
        if (watch(t, focus, walking)) {
            return;
        }
        if (openingFlick && t >= nextIdle) {
            // The first move of a clip is a quick flick, laid over any slow stroke still running below a count.
            openingFlick = false;
            micro(t, new double[]{homeYaw, homePitch}, walking, OPENING_COUNTS * quantum);
            nextIdle = hand.endTime(t, Stroke.Kind.IDLE) + hold(walking);
            return;
        }
        if (t < nextIdle || hand.has(Stroke.Kind.IDLE, Stroke.Kind.CATCH)) {
            return;
        }
        boolean closing = t >= closingAt - CLOSING_QUIET;
        // A glance still out when the closing quiet nears comes back before it, so the clip never ends on its return.
        boolean gazeTooLate = t >= closingAt - CLOSING_QUIET - GAZE_DWELL_HIGH - 12.0D;
        if (!Double.isNaN(gazeReturnAt)) {
            gazeReturnAt = Math.min(gazeReturnAt, closingAt - CLOSING_QUIET - 10.0D);
        }
        if (settlePending) {
            settlePending = false;
            settle(t, walking);
            nextIdle = hand.endTime(t, Stroke.Kind.IDLE) + hold(walking);
            return;
        }
        if (!Double.isNaN(gazeReturnAt) && pursuit == null) {
            if (t >= gazeReturnAt) {
                gazeReturnAt = Double.NaN;
                gazePoint = null;
                double miss = RETURN_MISS_LOW + (RETURN_MISS_HIGH - RETURN_MISS_LOW) * idle.nextDouble();
                double angle = idle.nextDouble() * 2.0D * Math.PI;
                homeYaw += miss * Math.cos(angle);
                homePitch = clampPitch(homePitch + miss * Math.sin(angle));
                remember(homeYaw - end[0], homePitch - end[1]);
                hand.add(Reach.LOOK.plan(Stroke.Kind.GAZE, t, end[0], end[1], homeYaw, homePitch, 0, speedCap(t, 0.0D), idle));
                nextIdle = hand.endTime(t, Stroke.Kind.GAZE) + hold(walking);
                return;
            }
            micro(t, gazePoint, walking);
        } else if (!gazeTooLate && pursuit == null && interest != null && interest.length > 0 && t >= calmUntil && t - lastGaze >= GAZE_GAP
                && idle.nextDouble() < gazeChance) {
            double[] point = interest[idle.nextInt(interest.length)];
            double pointYaw = end[0] + wrap(point[0] - end[0]);
            double pointPitch = clampPitch(point[1]);
            double away = Math.hypot(wrap(pointYaw - homeYaw), pointPitch - homePitch);
            if (away < 2.0D || away > GAZE_MAX) {
                micro(t, new double[]{homeYaw, homePitch}, walking);
            } else {
                double miss = 0.6D * Math.sqrt(idle.nextDouble());
                double angle = idle.nextDouble() * 2.0D * Math.PI;
                gazePoint = new double[]{pointYaw + miss * Math.cos(angle), clampPitch(pointPitch + miss * Math.sin(angle))};
                remember(gazePoint[0] - end[0], gazePoint[1] - end[1]);
                hand.add(Reach.LOOK.plan(Stroke.Kind.GAZE, t, end[0], end[1], gazePoint[0], gazePoint[1], 0, speedCap(t, 0.0D), idle));
                double arrive = hand.endTime(t, Stroke.Kind.GAZE);
                gazeReturnAt = arrive + GAZE_DWELL_LOW + (GAZE_DWELL_HIGH - GAZE_DWELL_LOW) * idle.nextDouble();
                lastGaze = t;
                nextIdle = arrive + hold(walking);
                return;
            }
        } else {
            double[] centre = pursuit != null ? new double[]{aimYaw, aimPitch} : new double[]{homeYaw, homePitch};
            if (!closing && pursuit == null && !walking && idle.nextDouble() < REAIM_CHANCE) {
                reaim(t, centre);
            } else {
                micro(t, centre, walking);
            }
        }
        nextIdle = hand.endTime(t, Stroke.Kind.IDLE) + hold(walking);
    }

    /**
     * Keeps a watched subject near the middle: once it has been more than the seeded threshold off the resting aim for
     * a reaction gap, a slow re-aim lands most of the way onto it and that becomes the new resting aim. Returns whether
     * it started one.
     */
    private boolean watch(double t, double[] focus, boolean walking) {
        if (focus == null || pursuit != null || !Double.isNaN(gazeReturnAt) || hand.has(Stroke.Kind.IDLE, Stroke.Kind.CATCH)) {
            focusSince = Double.NaN;
            return false;
        }
        double[] end = hand.end();
        double focusYaw = end[0] + wrap(focus[0] - end[0]);
        double focusPitch = clampPitch(focus[1]);
        double off = Math.hypot(focusYaw - homeYaw, focusPitch - homePitch);
        if (off <= focusThreshold || off > FOCUS_MAX) {
            focusSince = Double.NaN;
            return false;
        }
        if (Double.isNaN(focusSince)) {
            focusSince = t;
        }
        if (t - focusSince < focusReaction) {
            return false;
        }
        focusSince = Double.NaN;
        double gain = 0.85D + 0.17D * idle.nextDouble();
        homeYaw += (focusYaw - homeYaw) * gain;
        homePitch = clampPitch(homePitch + (focusPitch - homePitch) * gain);
        double dYaw = homeYaw - end[0];
        double dPitch = homePitch - end[1];
        double size = Math.hypot(dYaw, dPitch);
        double duration = Reach.clamp(3.0D + 1.6D * size + idle.nextGaussian() * 0.6D, 3.0D, 14.0D);
        hand.add(Reach.LOOK.shaped(Stroke.Kind.IDLE, t, dYaw, dPitch, countBound(duration, size), idle));
        remember(dYaw, dPitch);
        nextIdle = hand.endTime(t, Stroke.Kind.IDLE) + hold(walking);
        return true;
    }

    private void remember(double dYaw, double dPitch) {
        if (Math.hypot(dYaw, dPitch) > 1.0e-6D) {
            lastMoveYaw = dYaw;
            lastMovePitch = dPitch;
        }
    }

    /**
     * The small correction after a landed move: 0.15 to 0.7 deg over 60 to 130 ms, back against the move's direction
     * (it went a hair too far) two times in three, on along it otherwise.
     */
    private void settle(double t, boolean walking) {
        double scale = amplitude / DEFAULT_AMPLITUDE * (walking ? WALK_SCALE : 1.0D);
        double size = (SETTLE_LOW + (SETTLE_HIGH - SETTLE_LOW) * idle.nextDouble()) * Math.min(1.0D, scale);
        double base = Math.atan2(lastMovePitch, lastMoveYaw) + (idle.nextDouble() < 0.66D ? Math.PI : 0.0D);
        double angle = base + idle.nextGaussian() * 0.5D;
        double duration = Reach.clamp(1.2D + 1.4D * size + idle.nextGaussian() * 0.2D, 1.2D, 2.6D);
        hand.add(Reach.LOOK.shaped(Stroke.Kind.IDLE, t, size * Math.cos(angle), size * Math.sin(angle), countBound(duration, size), idle));
    }

    /** A slow re-aim of 1 to 2.6 deg over 0.25 to 0.7 s: toward {@code centre} when it has wandered, anywhere near it otherwise. */
    private void reaim(double t, double[] centre) {
        double scale = amplitude / DEFAULT_AMPLITUDE;
        double size = (REAIM_LOW + (REAIM_HIGH - REAIM_LOW) * idle.nextDouble()) * scale;
        double[] end = hand.end();
        double offYaw = wrap(centre[0] - end[0]);
        double offPitch = centre[1] - end[1];
        double away = Math.hypot(offYaw, offPitch);
        double angle;
        if (away > 0.4D * size) {
            angle = Math.atan2(offPitch, offYaw) + idle.nextGaussian() * 0.5D;
            size = Math.max(REAIM_LOW * scale, Math.min(size, away + 0.6D * scale));
        } else {
            angle = idle.nextDouble() * 2.0D * Math.PI;
            size = Math.min(size, 1.6D * scale);
        }
        double dYaw = size * Math.cos(angle);
        double dPitch = size * Math.sin(angle) * 0.7D;
        if (Math.abs(end[1] + dPitch) > 89.0D) {
            dPitch = -dPitch;
        }
        double duration = REAIM_TICKS_LOW + (REAIM_TICKS_HIGH - REAIM_TICKS_LOW) * idle.nextDouble();
        hand.add(Reach.LOOK.shaped(Stroke.Kind.IDLE, t, dYaw, dPitch, countBound(duration, Math.hypot(dYaw, dPitch)), idle));
    }

    /** Shortens an idle stroke of {@code size} deg so it moves at least {@link #COUNTS_PER_FRAME} mouse counts a frame on average. */
    private double countBound(double duration, double size) {
        if (!(quantum > 0.0D) || camera) {
            return duration;
        }
        double longest = size / quantum / COUNTS_PER_FRAME / 3.0D;
        return Math.max(1.0D, Math.min(duration, longest));
    }

    /**
     * A corrective flick of 0.3 to 1.5 deg (scaled by the drift amplitude) over 60 to 160 ms, pulled back toward
     * {@code centre}; a walking hand steers, larger and mostly sideways.
     */
    private void micro(double t, double[] centre, boolean walking) {
        micro(t, centre, walking, 0.0D);
    }

    /** A flick of at least {@code floor} degrees. */
    private void micro(double t, double[] centre, boolean walking, double floor) {
        double scale = amplitude / DEFAULT_AMPLITUDE * (walking ? WALK_SCALE : 1.0D);
        double size = Math.max(floor, (MICRO_LOW + (MICRO_HIGH - MICRO_LOW) * Math.pow(idle.nextDouble(), 1.2D)) * scale);
        double[] end = hand.end();
        double offYaw = wrap(centre[0] - end[0]);
        double offPitch = centre[1] - end[1];
        double away = Math.hypot(offYaw, offPitch);
        double bound = 1.1D * scale;
        double angle;
        if (away > 0.5D * bound) {
            angle = Math.atan2(offPitch, offYaw) + idle.nextGaussian() * 0.6D;
            size = Math.max(Math.max(floor, MICRO_LOW * scale), Math.min(size, away * (0.6D + 0.5D * idle.nextDouble())));
        } else if (walking) {
            angle = (idle.nextBoolean() ? 0.0D : Math.PI) + idle.nextGaussian() * 0.45D;
        } else {
            angle = idle.nextDouble() * 2.0D * Math.PI;
        }
        double share = walking ? 0.4D : 0.8D;
        double dYaw = size * Math.cos(angle);
        double dPitch = size * Math.sin(angle) * share;
        // The pitch share bends the direction toward yaw, not the size down: every flick is at least MICRO_LOW.
        double length = Math.hypot(dYaw, dPitch);
        if (length > 1.0e-9D) {
            dYaw *= size / length;
            dPitch *= size / length;
        }
        if (Math.abs(end[1] + dPitch) > 89.0D) {
            dPitch = -dPitch;
        }
        double duration = Reach.clamp(1.2D + 2.0D * Math.min(1.0D, size / (1.5D * scale)) + idle.nextGaussian() * 0.25D, 1.2D, 3.2D);
        hand.add(Reach.LOOK.shaped(Stroke.Kind.IDLE, t, dYaw, dPitch, countBound(duration, size), idle));
    }

    private double hold(boolean walking) {
        return walking ? WALK_HOLD_LOW + (WALK_HOLD_HIGH - WALK_HOLD_LOW) * idle.nextDouble()
                : HOLD_LOW + (HOLD_HIGH - HOLD_LOW) * idle.nextDouble();
    }

    private double speedCap(double now, double requested) {
        double cap = requested > 0.0D ? Math.min(requested, MAX_SPEED) : MAX_SPEED;
        return now < calmUntil ? Math.min(cap, CALM_SPEED) : cap;
    }

    boolean turning() {
        return hand.has(Stroke.Kind.AIM);
    }

    boolean tracking() {
        return pursuit != null;
    }

    boolean aimed() {
        return aimed;
    }

    double aimYaw() {
        return aimYaw;
    }

    double aimPitch() {
        return aimPitch;
    }

    /** The aim the idle hand settles around; view offsets of points of interest are relative to it. */
    double[] home() {
        return homeSet ? new double[]{homeYaw, homePitch} : hand.end();
    }

    boolean calm(double now) {
        return now < calmUntil;
    }

    static double wrap(double degrees) {
        double wrapped = degrees % 360.0D;
        if (wrapped >= 180.0D) {
            wrapped -= 360.0D;
        } else if (wrapped < -180.0D) {
            wrapped += 360.0D;
        }
        return wrapped;
    }

    static double clampPitch(double pitch) {
        return Math.max(-90.0D, Math.min(90.0D, pitch));
    }

    /** {yaw, pitch} that look along the offset {dx, dy, dz}. */
    static double[] angles(double dx, double dy, double dz) {
        return new double[]{Math.toDegrees(Math.atan2(-dx, dz)), Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)))};
    }

    /**
     * Projects a world point for a camera at the eye with this yaw, pitch, vertical fov and aspect. Returns {u, v, depth}:
     * u and v in 0..1 of the frame from the top left, depth along the view axis, negative behind the camera.
     */
    static double[] project(double eyeX, double eyeY, double eyeZ, double yaw, double pitch, double fov, double aspect,
                            double x, double y, double z) {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double fx = -Math.sin(yawRad) * Math.cos(pitchRad);
        double fy = -Math.sin(pitchRad);
        double fz = Math.cos(yawRad) * Math.cos(pitchRad);
        double rx = -Math.cos(yawRad);
        double rz = -Math.sin(yawRad);
        double ux = -rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy;
        double dx = x - eyeX;
        double dy = y - eyeY;
        double dz = z - eyeZ;
        double depth = dx * fx + dy * fy + dz * fz;
        double right = dx * rx + dz * rz;
        double up = dx * ux + dy * uy + dz * uz;
        double half = Math.tan(Math.toRadians(fov) / 2.0D);
        return new double[]{0.5D + 0.5D * right / (depth * half * aspect), 0.5D - 0.5D * up / (depth * half), depth};
    }

    /**
     * Under-gain smooth pursuit: the view's velocity follows a seeded 72 to 92 percent of the target's (wandering
     * slowly), with a first-order lag of about half {@code lag}; when the predicted miss grows past a seeded threshold,
     * a catch-up move closes it, then a refractory pause.
     */
    private static final class Pursuit {
        private double remaining;
        private double tau;
        private double maxSpeed;
        private double gain;
        private double threshold;
        private double refractory;
        private boolean operator;
        private double perceive = 1.0D;
        private double reframe = 1.0D;
        private double catchAt = Double.POSITIVE_INFINITY;
        private double seenYaw;
        private double seenPitch;
        private boolean engaged;
        private double wobble;
        private double gainTarget;
        private double nextGain = Double.NEGATIVE_INFINITY;
        private boolean fresh = true;
        private double lastYaw;
        private double lastPitch;
        private double targetVelocityYaw;
        private double targetVelocityPitch;
        private double velocityYaw;
        private double velocityPitch;
        private double nextCatch = Double.NEGATIVE_INFINITY;

        private Pursuit(int ticks, int lag, double maxSpeed, RandomGenerator random) {
            remaining = ticks;
            tau = Reach.clamp(0.5D * lag, 1.0D, 6.0D);
            this.maxSpeed = maxSpeed;
            gain = 0.72D + 0.2D * random.nextDouble();
            threshold = (1.8D + 1.7D * random.nextDouble()) * Math.sqrt(lag / 4.0D);
            refractory = 3.0D + 3.0D * random.nextDouble();
        }

        /** A camera operator: {@code threshold} is the soft deadzone, {@code tau} how fast it picks up speed. */
        private static Pursuit operator(int ticks, int lag, double maxSpeed, RandomGenerator random) {
            Pursuit run = new Pursuit(ticks, lag, maxSpeed, random);
            run.operator = true;
            run.gain = 0.75D + 0.2D * random.nextDouble();
            run.threshold = FILM_DEADZONE_LOW + (FILM_DEADZONE_HIGH - FILM_DEADZONE_LOW) * random.nextDouble();
            run.reframe = FILM_REFRAME_LOW + (FILM_REFRAME_HIGH - FILM_REFRAME_LOW) * random.nextDouble();
            run.tau = FILM_SPEED_UP_LOW + (FILM_SPEED_UP_HIGH - FILM_SPEED_UP_LOW) * random.nextDouble();
            run.catchAt = FILM_CATCH_LOW + (FILM_CATCH_HIGH - FILM_CATCH_LOW) * random.nextDouble();
            run.perceive = Reach.clamp(0.5D * lag, 2.0D, 8.0D);
            run.refractory = 8.0D + 8.0D * random.nextDouble();
            return run;
        }

        private void extend(int ticks, int lag, double maxSpeed) {
            remaining = ticks;
            if (!operator) {
                tau = Reach.clamp(0.5D * lag, 1.0D, 6.0D);
            }
            this.maxSpeed = maxSpeed;
        }
    }
}
