package art.arcane.adapt.clientui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Checks the bridge's pure motion math without Minecraft on the classpath, sampled the way the hidden client renders:
 * at 60 fps, three frames per tick at partials 0, 1/3 and 2/3. From bukkit/src/test/client/ui:
 *
 * <pre>
 * javac -d /tmp/human-motion bridge/common/java/art/arcane/adapt/clientui/{Stroke,Reach,Hand,ViewMotion,CursorMotion}.java \
 *     tools/HumanMotionCheck.java
 * java -cp /tmp/human-motion art.arcane.adapt.clientui.HumanMotionCheck
 * </pre>
 */
public final class HumanMotionCheck {
    private static final double FRAME = 1.0D / 3.0D;
    private static final double QUANTUM = ViewMotion.quantum(ViewMotion.DEFAULT_SENSITIVITY);
    private static final List<String> FAILURES = new ArrayList<>();
    private static int checks;

    private HumanMotionCheck() {
    }

    public static void main(String[] args) {
        quantumMatchesTheGame();
        determinism();
        fittsDurations();
        speedPeaksEarly();
        firstMovementGainAndCorrections();
        axesAreNotSynchronised();
        noTwoTurnsShareAShape();
        bigTurnsSplit();
        looksLandAndClear();
        perFrameVelocityIsContinuous();
        speedCap();
        superposedLookHasNoJump();
        calmCapsTurns();
        idleHoldsAndFlicks();
        walkingIdleIsBusier();
        restingViewIsNeverQuietLong();
        walkingViewSteers();
        cameraWandersWithoutHolds();
        gazeStaysNearAndReturnsOff();
        firstIdleMoveComesEarly();
        gazeShiftsToInterestAndBack();
        trackFollowsWithCatchUps();
        trackAcquiresAFarTarget();
        retrackKeepsTheMotion();
        instantLook();
        aimErrorStaysInsideTheCone();
        externalShiftIsFollowed();
        teleportMovesTheCameraHome();
        timingRanges();
        pointerLandsOffCentreAndDwells();
        pointerIdleNudges();
        pointerDurationsFollowFitts();
        projection();
        openingMovesAtOnce();
        landedTurnSettles();
        restingHandReaims();
        idleMovesInWholeCounts();
        watchedSubjectIsFollowed();
        closingTailStaysSmall();
        filmFollowsWithoutHolds();
        filmReframesInsideTheCatch();
        pointerArcs();
        if (!FAILURES.isEmpty()) {
            FAILURES.forEach(failure -> System.out.println("FAIL " + failure));
            System.out.println(FAILURES.size() + " of " + checks + " checks failed");
            System.exit(1);
        }
        System.out.println("OK " + checks + " checks passed");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            FAILURES.add(message);
        }
    }

    /** A view fed back its own output, as the game holds the rotation between frames. */
    private static final class Sim {
        final ViewMotion view = new ViewMotion();
        double yaw;
        double pitch;
        double time;
        final List<double[]> frames = new ArrayList<>();

        Sim(long seed, double yaw, double pitch, double time) {
            view.reseed(seed, ViewMotion.DEFAULT_SENSITIVITY);
            this.yaw = yaw;
            this.pitch = pitch;
            this.time = time;
            view.observe(yaw, pitch);
            frame(null, null, false);
        }

        double[] focus;

        void frame(double[] target, double[][] interest, boolean walking) {
            double[] out = view.evaluate(time, yaw, pitch, target, interest, focus, walking, false);
            yaw = out[0];
            pitch = out[1];
            frames.add(new double[]{time, yaw, pitch});
        }

        /** Runs frames at 60 fps for {@code ticks}; {@code target} gives the track aim at a time, or null. */
        void run(double ticks, java.util.function.DoubleFunction<double[]> target, double[][] interest, boolean walking) {
            int count = (int) Math.round(ticks * 3.0D);
            for (int index = 0; index < count; index++) {
                time += FRAME;
                frame(target == null ? null : target.apply(time), interest, walking);
            }
        }

        int look(double toYaw, double toPitch, ViewMotion.Style style) {
            return view.look(time, toYaw, toPitch, 0, style, 0.0D, 0.0D, 0.0D);
        }
    }

    private static List<Double> speeds(List<double[]> frames, int from) {
        List<Double> speeds = new ArrayList<>();
        for (int index = Math.max(1, from); index < frames.size(); index++) {
            double[] a = frames.get(index - 1);
            double[] b = frames.get(index);
            speeds.add(Math.hypot(b[1] - a[1], b[2] - a[2]));
        }
        return speeds;
    }

    private static double longestStill(List<double[]> frames, int from) {
        int run = 0;
        int longest = 0;
        for (int index = Math.max(1, from); index < frames.size(); index++) {
            double[] a = frames.get(index - 1);
            double[] b = frames.get(index);
            run = a[1] == b[1] && a[2] == b[2] ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return longest / 60.0D;
    }

    private static void quantumMatchesTheGame() {
        check(Math.abs(ViewMotion.quantum(0.5D) - 0.15D) < 1e-12, "sensitivity 0.5 turns 0.15 deg per count, got " + ViewMotion.quantum(0.5D));
        check(ViewMotion.quantum(1.0D) > ViewMotion.quantum(0.2D), "higher sensitivity turns further per count");
        Sim sim = new Sim(41L, 10.0D, 5.0D, 100.0D);
        sim.look(37.3D, -11.7D, ViewMotion.Style.SACCADE);
        sim.run(60.0D, null, null, false);
        boolean onGrid = true;
        for (double[] frame : sim.frames) {
            double counts = (frame[1] - 10.0D) / QUANTUM;
            onGrid &= Math.abs(counts - Math.rint(counts)) < 1e-3;
        }
        check(onGrid, "every frame is a whole number of mouse counts from the anchor");
    }

    private static List<double[]> scripted(long seed) {
        Sim sim = new Sim(seed, 0.0D, 0.0D, 200.0D);
        sim.run(8.0D, null, null, false);
        sim.look(80.0D, 12.0D, ViewMotion.Style.SACCADE);
        sim.run(30.0D, null, null, true);
        sim.view.track(sim.time, 60, 4, 0.0D);
        sim.run(60.0D, t -> new double[]{80.0D + 0.8D * (t - 238.0D), 10.0D}, null, false);
        sim.view.drift(sim.time, true, 1.2D, 0.5D, 0.0D);
        sim.run(80.0D, null, new double[][]{{120.0D, 20.0D}}, false);
        List<double[]> result = new ArrayList<>(sim.frames);
        CursorMotion pointer = new CursorMotion();
        SplittableRandom random = new SplittableRandom(seed);
        pointer.place(320.0D, 180.0D);
        pointer.move(0.0D, 100.0D, 60.0D, 0, CursorMotion.LAND, random);
        for (int index = 0; index < 180; index++) {
            double[] point = pointer.evaluate(index * FRAME, true, random);
            result.add(new double[]{index, point[0], point[1]});
        }
        return result;
    }

    private static void determinism() {
        List<double[]> first = scripted(11L);
        List<double[]> second = scripted(11L);
        List<double[]> other = scripted(12L);
        boolean same = first.size() == second.size();
        boolean differs = false;
        for (int index = 0; same && index < first.size(); index++) {
            same = first.get(index)[1] == second.get(index)[1] && first.get(index)[2] == second.get(index)[2];
            differs |= index < other.size() && first.get(index)[1] != other.get(index)[1];
        }
        check(same, "the same seed and commands replay the same frames");
        check(differs, "another seed moves differently");
    }

    private static double primaryTicks(double amplitude, long seed) {
        List<Stroke> strokes = Reach.LOOK.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, amplitude, 0.0D, 0, ViewMotion.MAX_SPEED, new SplittableRandom(seed));
        return strokes.get(0).end() - strokes.get(0).start;
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compare);
        return sorted.get(sorted.size() / 2);
    }

    private static void fittsDurations() {
        SplittableRandom seeds = new SplittableRandom(3L);
        List<Double> small = new ArrayList<>();
        List<Double> large = new ArrayList<>();
        for (int index = 0; index < 400; index++) {
            small.add(primaryTicks(2.0D + 6.0D * seeds.nextDouble(), seeds.nextLong()) * 50.0D);
            large.add(primaryTicks(60.0D + 40.0D * seeds.nextDouble(), seeds.nextLong()) * 50.0D);
        }
        double smallMedian = median(small);
        double largeMedian = median(large);
        check(smallMedian >= 150.0D && smallMedian <= 250.0D, "a 2 to 8 deg correction takes 150 to 250 ms, median " + smallMedian);
        check(largeMedian >= 300.0D && largeMedian <= 550.0D, "a 60 to 100 deg turn takes 300 to 550 ms, median " + largeMedian);
        double previous = 0.0D;
        boolean grows = true;
        for (double amplitude : new double[]{2.0D, 8.0D, 25.0D, 60.0D, 95.0D}) {
            List<Double> durations = new ArrayList<>();
            for (int index = 0; index < 200; index++) {
                durations.add(primaryTicks(amplitude, seeds.nextLong()));
            }
            double value = median(durations);
            grows &= value > previous;
            previous = value;
        }
        check(grows, "turn duration grows with amplitude");
        Reach narrow = new Reach(100.0D, 62.0D, 1.0D, 1.0D, 0.9D, 1.06D, 100.0D, 140.0D, true, 0.02D, 0.07D);
        check(narrow.fitts(30.0D, 1.0D, new SplittableRandom(1L)) > Reach.LOOK.fitts(30.0D, 8.0D, new SplittableRandom(1L)),
                "a smaller target takes longer");
    }

    private static void speedPeaksEarly() {
        SplittableRandom seeds = new SplittableRandom(5L);
        double lowest = 1.0D;
        double highest = 0.0D;
        for (int index = 0; index < 500; index++) {
            Stroke stroke = Reach.LOOK.shaped(Stroke.Kind.AIM, 0.0D, 40.0D, 0.0D, 6.0D + 4.0D * seeds.nextDouble(), seeds);
            int samples = 4000;
            double span = stroke.end();
            double begin = Double.NaN;
            double finish = Double.NaN;
            double peak = 0.0D;
            double peakAt = 0.0D;
            double last = 0.0D;
            for (int sample = 1; sample <= samples; sample++) {
                double t = span * sample / samples;
                double yaw = stroke.offset(t)[0];
                if (Double.isNaN(begin) && yaw > 0.0D) {
                    begin = t - span / samples;
                }
                if (Double.isNaN(finish) && yaw >= 40.0D - 1e-12) {
                    finish = t;
                }
                if (yaw - last > peak) {
                    peak = yaw - last;
                    peakAt = t;
                }
                last = yaw;
            }
            double at = (peakAt - begin) / (finish - begin);
            lowest = Math.min(lowest, at);
            highest = Math.max(highest, at);
        }
        check(lowest >= 0.29D && highest <= 0.47D, "speed peaks at 30 to 45 percent of the duration, got " + lowest + " to " + highest);
    }

    private static void firstMovementGainAndCorrections() {
        SplittableRandom seeds = new SplittableRandom(7L);
        int[] counts = new int[3];
        boolean gains = true;
        boolean slower = true;
        boolean gaps = true;
        boolean lands = true;
        for (int index = 0; index < 600; index++) {
            double amplitude = 5.0D + 90.0D * seeds.nextDouble();
            List<Stroke> strokes = Reach.LOOK.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, amplitude, 0.0D, 0, ViewMotion.MAX_SPEED, new SplittableRandom(seeds.nextLong()));
            double gain = strokes.get(0).da / amplitude;
            gains &= gain >= 0.9D - 0.05D && gain <= 1.06D + 0.05D;
            int corrections = strokes.size() - 1;
            check(corrections >= 0 && corrections <= 2, "zero to two corrections, got " + corrections);
            counts[Math.min(2, corrections)]++;
            double endA = 0.0D;
            double endB = 0.0D;
            for (int stroke = 0; stroke < strokes.size(); stroke++) {
                endA += strokes.get(stroke).da;
                endB += strokes.get(stroke).db;
                if (stroke > 0) {
                    Stroke before = strokes.get(stroke - 1);
                    Stroke after = strokes.get(stroke);
                    slower &= after.peakSpeed() < before.peakSpeed() && after.amplitude() < before.amplitude();
                    double gap = after.start - before.end();
                    gaps &= gap >= Reach.GAP_LOW - 1e-9 && gap <= Reach.GAP_HIGH + 1e-9;
                }
            }
            lands &= Math.hypot(endA - amplitude, endB) < 0.35D + 1e-9;
        }
        check(gains, "the first movement lands 90 to 106 percent of the way, give or take the sideways miss");
        check(slower, "each correction is smaller and slower than the movement before it");
        check(gaps, "corrections follow a reaction gap of 80 to 200 ms");
        check(lands, "the last movement lands within 0.35 deg of the aim");
        check(counts[0] > 0 && counts[1] > 0 && counts[2] > 0, "turns end with 0, 1 and 2 corrections: " + counts[0] + "/" + counts[1] + "/" + counts[2]);
    }

    private static void axesAreNotSynchronised() {
        SplittableRandom seeds = new SplittableRandom(9L);
        int apart = 0;
        for (int index = 0; index < 200; index++) {
            Stroke stroke = Reach.LOOK.shaped(Stroke.Kind.AIM, 0.0D, 30.0D, 20.0D, 8.0D, seeds);
            double yawDone = Double.NaN;
            double pitchDone = Double.NaN;
            for (int sample = 0; sample <= 2000; sample++) {
                double t = stroke.end() * sample / 2000.0D;
                double[] offset = stroke.offset(t);
                if (Double.isNaN(yawDone) && Math.abs(offset[0] - 30.0D) < 1e-6) {
                    yawDone = t;
                }
                if (Double.isNaN(pitchDone) && Math.abs(offset[1] - 20.0D) < 1e-6) {
                    pitchDone = t;
                }
            }
            apart += Math.abs(yawDone - pitchDone) > 0.2D ? 1 : 0;
        }
        check(apart > 150, "yaw and pitch finish at different times in most turns: " + apart + " of 200");
        Stroke bent = new Stroke(Stroke.Kind.AIM, 0.0D, 50.0D, 0.0D, 0.0D, 8.0D, 0.0D, 8.0D, 0.75D, 0.05D);
        check(Math.abs(bent.offset(4.0D)[1]) > 1.0D, "the path bows sideways");
    }

    private static void noTwoTurnsShareAShape() {
        Sim sim = new Sim(13L, 0.0D, 0.0D, 50.0D);
        Set<String> shapes = new HashSet<>();
        SplittableRandom script = new SplittableRandom(14L);
        int turns = 20;
        for (int index = 0; index < turns; index++) {
            double toYaw = sim.yaw + (script.nextBoolean() ? 1 : -1) * (20.0D + 40.0D * script.nextDouble());
            int from = sim.frames.size();
            int length = sim.look(toYaw, script.nextDouble() * 20.0D - 10.0D, ViewMotion.Style.SACCADE);
            sim.run(length + 2.0D, null, null, false);
            List<Double> speeds = speeds(sim.frames, from);
            StringBuilder shape = new StringBuilder();
            for (int frame = 0; frame < Math.min(12, speeds.size()); frame++) {
                shape.append(Math.round(speeds.get(frame) / Math.max(1e-9, toYaw - sim.yaw + 60.0D) * 1000.0D)).append(',');
            }
            shapes.add(length + ":" + shape);
        }
        check(shapes.size() == turns, "no two turns share a shape: " + shapes.size() + " distinct of " + turns);
    }

    private static void bigTurnsSplit() {
        SplittableRandom seeds = new SplittableRandom(15L);
        int split = 0;
        for (int index = 0; index < 100; index++) {
            List<Stroke> strokes = Reach.LOOK.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 165.0D, 0.0D, 0, ViewMotion.MAX_SPEED, new SplittableRandom(seeds.nextLong()));
            if (strokes.size() >= 2 && strokes.get(0).amplitude() < 0.8D * 165.0D && strokes.get(1).start < strokes.get(0).end()) {
                split++;
            }
        }
        check(split >= 95, "a 165 deg turn goes in two overlapping movements: " + split + " of 100");
    }

    private static void looksLandAndClear() {
        SplittableRandom cases = new SplittableRandom(17L);
        double worstMiss = 0.0D;
        boolean clears = true;
        for (int index = 0; index < 300; index++) {
            Sim sim = new Sim(cases.nextLong(), cases.nextDouble(-180.0D, 180.0D), cases.nextDouble(-60.0D, 60.0D), 10.0D + index);
            sim.view.drift(sim.time, false, 1.2D, 0.0D, 0.0D);
            double toYaw = cases.nextDouble(-540.0D, 540.0D);
            double toPitch = cases.nextDouble(-89.0D, 89.0D);
            ViewMotion.Style style = cases.nextBoolean() ? ViewMotion.Style.SACCADE : ViewMotion.Style.PURSUIT;
            int length = sim.look(toYaw, toPitch, style);
            sim.run(length, null, null, false);
            sim.run(1.0D / 3.0D, null, null, false);
            clears &= !sim.view.turning();
            worstMiss = Math.max(worstMiss, Math.hypot(ViewMotion.wrap(sim.yaw - toYaw), sim.pitch - toPitch));
        }
        check(clears, "turning clears by the reported length");
        check(worstMiss <= 0.35D + QUANTUM, "looks settle within 0.35 deg plus a count of the aim, worst " + worstMiss);
    }

    private static void perFrameVelocityIsContinuous() {
        SplittableRandom cases = new SplittableRandom(19L);
        int moving = 0;
        int repeated = 0;
        int[] phase = new int[3];
        for (int index = 0; index < 60; index++) {
            Sim sim = new Sim(cases.nextLong(), 0.0D, 0.0D, 30.0D);
            sim.view.drift(sim.time, false, 1.2D, 0.0D, 0.0D);
            int from = sim.frames.size();
            int length = sim.look(30.0D + 90.0D * cases.nextDouble(), cases.nextDouble(-20.0D, 20.0D), ViewMotion.Style.SACCADE);
            sim.run(length, null, null, false);
            List<double[]> frames = sim.frames;
            double lastYaw = Double.NaN;
            double lastPitch = Double.NaN;
            for (int frame = from + 1; frame < frames.size(); frame++) {
                double vYaw = frames.get(frame)[1] - frames.get(frame - 1)[1];
                double vPitch = frames.get(frame)[2] - frames.get(frame - 1)[2];
                if (Math.hypot(vYaw, vPitch) > 1.0D) {
                    moving++;
                    if (Math.hypot(vYaw - lastYaw, vPitch - lastPitch) < QUANTUM * 0.5D) {
                        repeated++;
                    } else {
                        phase[frame % 3]++;
                    }
                }
                lastYaw = vYaw;
                lastPitch = vPitch;
            }
        }
        double share = (double) repeated / moving;
        int changes = phase[0] + phase[1] + phase[2];
        double locked = (double) Math.max(phase[0], Math.max(phase[1], phase[2])) / changes;
        check(share < 0.12D, "under 12 percent of fast frames repeat the previous frame's velocity, got " + share);
        check(locked < 0.45D, "velocity changes do not lock to one frame phase of the tick, worst phase share " + locked);
    }

    private static void speedCap() {
        SplittableRandom cases = new SplittableRandom(21L);
        double worst = 0.0D;
        for (int index = 0; index < 200; index++) {
            Sim sim = new Sim(cases.nextLong(), 0.0D, 0.0D, 30.0D);
            int length = sim.look(cases.nextDouble(-180.0D, 180.0D), cases.nextDouble(-80.0D, 80.0D), ViewMotion.Style.SACCADE);
            sim.run(length, null, null, false);
            for (int frame = 3; frame < sim.frames.size(); frame++) {
                double[] a = sim.frames.get(frame - 3);
                double[] b = sim.frames.get(frame);
                worst = Math.max(worst, Math.hypot(b[1] - a[1], b[2] - a[2]));
            }
        }
        check(worst <= ViewMotion.MAX_SPEED + 2.0D * QUANTUM, "no tick of a turn moves more than " + ViewMotion.MAX_SPEED + " deg, worst " + worst);
    }

    private static void superposedLookHasNoJump() {
        Sim sim = new Sim(23L, 0.0D, 0.0D, 30.0D);
        sim.view.drift(sim.time, false, 1.2D, 0.0D, 0.0D);
        sim.look(70.0D, 0.0D, ViewMotion.Style.SACCADE);
        sim.run(3.0D, null, null, false);
        int from = sim.frames.size() - 2;
        sim.look(40.0D, 15.0D, ViewMotion.Style.SACCADE);
        sim.run(12.0D, null, null, false);
        List<Double> speeds = speeds(sim.frames, from);
        double jump = 0.0D;
        for (int index = 1; index < Math.min(4, speeds.size()); index++) {
            jump = Math.max(jump, Math.abs(speeds.get(index) - speeds.get(index - 1)));
        }
        check(jump < 3.0D, "a look sent mid-turn blends into it, largest frame-to-frame speed change " + jump);
    }

    private static void calmCapsTurns() {
        Sim sim = new Sim(25L, 0.0D, 0.0D, 30.0D);
        sim.view.drift(sim.time, true, 1.2D, 0.0D, 40.0D);
        int from = sim.frames.size();
        int length = sim.look(120.0D, 0.0D, ViewMotion.Style.SACCADE);
        sim.run(length, null, null, false);
        double worst = 0.0D;
        for (int frame = from + 3; frame < sim.frames.size(); frame++) {
            worst = Math.max(worst, Math.abs(sim.frames.get(frame)[1] - sim.frames.get(frame - 3)[1]));
        }
        check(worst <= ViewMotion.CALM_SPEED + 2.0D * QUANTUM, "a calm window caps turns at " + ViewMotion.CALM_SPEED + " deg per tick, worst " + worst);
    }

    private static void idleHoldsAndFlicks() {
        SplittableRandom cases = new SplittableRandom(27L);
        double worstStill = 0.0D;
        double shortestLongHold = Double.MAX_VALUE;
        double furthest = 0.0D;
        boolean creeps = false;
        int flicks = 0;
        for (int index = 0; index < 20; index++) {
            Sim sim = new Sim(cases.nextLong(), 30.0D, 5.0D, 500.0D);
            sim.run(400.0D, null, null, false);
            worstStill = Math.max(worstStill, longestStill(sim.frames, 1));
            shortestLongHold = Math.min(shortestLongHold, longestStill(sim.frames, 1));
            int same = 0;
            double lastSpeed = -1.0D;
            for (int frame = 1; frame < sim.frames.size(); frame++) {
                double[] a = sim.frames.get(frame - 1);
                double[] b = sim.frames.get(frame);
                furthest = Math.max(furthest, Math.hypot(b[1] - 30.0D, b[2] - 5.0D));
                double speed = Math.hypot(b[1] - a[1], b[2] - a[2]);
                if (speed > 0.0D && Math.abs(speed - lastSpeed) < 1e-9) {
                    same++;
                    creeps |= same >= 6;
                } else {
                    same = 0;
                }
                if (speed > 0.0D && lastSpeed == 0.0D) {
                    flicks++;
                }
                lastSpeed = speed;
            }
        }
        check(worstStill <= 0.9D, "a drifting view is never still for more than 0.9 s, worst " + worstStill);
        check(shortestLongHold >= 0.25D, "a drifting view does hold still for spells of 0.25 s and more, shortest longest " + shortestLongHold);
        check(!creeps, "no idle motion creeps at constant speed for 6 frames");
        check(flicks > 20 * 400 / 20 / 2, "the resting hand flicks every second or so, " + flicks + " flicks in 400 s");
        check(furthest < 3.0D, "idle stays within 3 deg of the aim, furthest " + furthest);
        Sim off = new Sim(28L, 0.0D, 0.0D, 10.0D);
        off.view.drift(off.time, false, 1.2D, 0.0D, 0.0D);
        off.run(40.0D, null, null, false);
        double[] first = off.frames.get(0);
        double[] last = off.frames.get(off.frames.size() - 1);
        check(first[1] == last[1] && first[2] == last[2], "drift off holds the view exactly");
    }

    private static void walkingIdleIsBusier() {
        int resting = 0;
        int walking = 0;
        for (long seed = 0L; seed < 10L; seed++) {
            Sim still = new Sim(seed, 0.0D, 0.0D, 100.0D);
            still.run(200.0D, null, null, false);
            Sim walk = new Sim(seed, 0.0D, 0.0D, 100.0D);
            walk.run(200.0D, null, null, true);
            resting += moves(still.frames);
            walking += moves(walk.frames);
        }
        check(walking > resting, "a walking view corrects more often than a resting one: " + walking + " vs " + resting);
    }

    /** Longest run of frames whose view travelled under {@code limit} deg over the {@code window} frames around them, in s. */
    private static double longestQuiet(List<double[]> frames, int window, double limit) {
        double[] travel = new double[frames.size()];
        for (int index = 1; index < frames.size(); index++) {
            double[] a = frames.get(index - 1);
            double[] b = frames.get(index);
            travel[index] = Math.hypot(b[1] - a[1], b[2] - a[2]);
        }
        int half = window / 2;
        int run = 0;
        int longest = 0;
        for (int index = half + 1; index < frames.size() - half; index++) {
            double sum = 0.0D;
            for (int other = index - half; other <= index + half; other++) {
                sum += travel[other];
            }
            run = sum < limit ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return longest / 60.0D;
    }

    private static void restingViewIsNeverQuietLong() {
        double worst = 0.0D;
        for (long seed = 40L; seed < 60L; seed++) {
            for (double sensitivity : new double[]{0.25D, 0.5D}) {
                Sim sim = new Sim(seed, 10.0D, 4.0D, 300.0D);
                sim.view.reseed(seed, sensitivity);
                sim.run(400.0D, null, null, false);
                worst = Math.max(worst, longestQuiet(sim.frames, 15, 0.26D));
            }
        }
        // The clip gate's quiet rule: under 4 px (0.26 deg) over a quarter second for more than 0.75 s.
        check(worst <= 0.75D, "a resting view never goes 0.75 s without 0.26 deg of motion in a quarter second, worst " + worst);
    }

    private static void walkingViewSteers() {
        double worst = 0.0D;
        for (long seed = 60L; seed < 75L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 8.0D, 300.0D);
            sim.view.track(sim.time, 400, 5, 0.0D);
            sim.run(200.0D, time -> new double[]{0.0D, 8.0D}, null, true);
            int run = 0;
            int longest = 0;
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            for (double[] frame : sim.frames.subList(30, sim.frames.size())) {
                low = Math.min(low, frame[1]);
                high = Math.max(high, frame[1]);
                if (high - low > 0.3D) {
                    run = 0;
                    low = frame[1];
                    high = frame[1];
                } else {
                    run++;
                }
                longest = Math.max(longest, run);
            }
            worst = Math.max(worst, longest / 60.0D);
        }
        check(worst <= 0.75D, "a walking view steers: yaw never stays within 0.3 deg for over 0.75 s, worst " + worst);
    }

    private static void cameraWandersWithoutHolds() {
        double worstQuiet = 0.0D;
        double furthest = 0.0D;
        boolean creeps = false;
        boolean differs = false;
        double[] firstPath = null;
        for (long seed = 80L; seed < 95L; seed++) {
            Sim sim = new Sim(seed, 40.0D, 6.0D, 300.0D);
            sim.view.reseed(seed, 0.25D);
            sim.view.look(sim.time, 40.0D, 6.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            sim.view.drift(sim.time, true, 1.2D, 0.0D, 0.0D, true);
            sim.run(400.0D, null, null, false);
            worstQuiet = Math.max(worstQuiet, longestQuiet(sim.frames, 15, 0.26D));
            int same = 0;
            double last = -1.0D;
            for (int frame = 1; frame < sim.frames.size(); frame++) {
                double[] a = sim.frames.get(frame - 1);
                double[] b = sim.frames.get(frame);
                furthest = Math.max(furthest, Math.hypot(b[1] - 40.0D, b[2] - 6.0D));
                double speed = Math.hypot(b[1] - a[1], b[2] - a[2]);
                same = speed > 0.0D && Math.abs(speed - last) < 1e-9 ? same + 1 : 0;
                creeps |= same >= 8;
                last = speed;
            }
            double[] path = sim.frames.get(600);
            if (firstPath == null) {
                firstPath = path;
            } else {
                differs |= path[1] != firstPath[1];
            }
        }
        check(worstQuiet <= 0.3D, "a filming camera is never quiet for over 0.3 s, worst " + worstQuiet);
        check(furthest < 4.0D, "a filming camera wanders within 4 deg of its framing, furthest " + furthest);
        check(!creeps, "a filming camera never holds one speed for 8 frames");
        check(differs, "each seed wanders its own way");
    }

    private static void gazeStaysNearAndReturnsOff() {
        boolean farTaken = false;
        int returns = 0;
        int exact = 0;
        for (long seed = 0L; seed < 20L; seed++) {
            Sim far = new Sim(seed, 0.0D, 0.0D, 100.0D);
            far.view.look(far.time, 0.0D, 0.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            far.view.drift(far.time, true, 1.2D, 0.9D, 0.0D);
            far.run(300.0D, null, new double[][]{{80.0D, 5.0D}}, false);
            for (double[] frame : far.frames) {
                farTaken |= Math.abs(frame[1]) > 20.0D;
            }
            Sim near = new Sim(seed, 0.0D, 0.0D, 100.0D);
            near.view.look(near.time, 0.0D, 0.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            near.view.drift(near.time, true, 1.2D, 0.9D, 0.0D);
            boolean there = false;
            for (int step = 0; step < 900; step++) {
                near.run(1.0D / 3.0D, null, new double[][]{{20.0D, 6.0D}}, false);
                double[] frame = near.frames.get(near.frames.size() - 1);
                if (Math.hypot(frame[1] - 20.0D, frame[2] - 6.0D) < 2.0D) {
                    there = true;
                } else if (there && !near.view.turning() && Math.hypot(frame[1], frame[2]) < 4.0D) {
                    double[] home = near.view.home();
                    returns++;
                    exact += Math.hypot(home[0], home[1]) < 0.2D ? 1 : 0;
                    there = false;
                }
            }
        }
        check(!farTaken, "a resting view does not glance 80 deg round to a point of interest");
        check(returns > 10 && exact <= returns / 20, "a glance comes back near, not onto, where it left: " + exact + " exact of " + returns);
    }

    private static void firstIdleMoveComesEarly() {
        double latest = 0.0D;
        for (long seed = 100L; seed < 140L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 0.0D, 50.0D);
            sim.run(20.0D, null, null, false);
            int first = sim.frames.size();
            for (int frame = 1; frame < sim.frames.size(); frame++) {
                if (sim.frames.get(frame)[1] != sim.frames.get(0)[1] || sim.frames.get(frame)[2] != sim.frames.get(0)[2]) {
                    first = frame;
                    break;
                }
            }
            latest = Math.max(latest, first / 60.0D);
        }
        check(latest <= 0.35D, "after a reseed the resting hand moves within 0.35 s, latest " + latest);
    }

    private static int moves(List<double[]> frames) {
        int count = 0;
        for (int frame = 1; frame < frames.size(); frame++) {
            count += frames.get(frame)[1] != frames.get(frame - 1)[1] ? 1 : 0;
        }
        return count;
    }

    private static void gazeShiftsToInterestAndBack() {
        int shifted = 0;
        int returned = 0;
        for (long seed = 0L; seed < 20L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 0.0D, 100.0D);
            sim.view.look(sim.time, 0.0D, 0.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            sim.view.drift(sim.time, true, 1.2D, 0.5D, 0.0D);
            sim.run(400.0D, null, new double[][]{{25.0D, 10.0D}}, false);
            boolean there = false;
            boolean back = false;
            for (double[] frame : sim.frames) {
                if (Math.hypot(frame[1] - 25.0D, frame[2] - 10.0D) < 3.0D) {
                    there = true;
                } else if (there && Math.hypot(frame[1], frame[2]) < 3.0D) {
                    back = true;
                }
            }
            shifted += there ? 1 : 0;
            returned += back ? 1 : 0;
        }
        check(shifted >= 15, "a resting view glances at a named point of interest: " + shifted + " of 20");
        check(returned >= 15, "and comes back to its aim: " + returned + " of 20");
        Sim calm = new Sim(3L, 0.0D, 0.0D, 100.0D);
        calm.view.look(calm.time, 0.0D, 0.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
        calm.view.drift(calm.time, true, 1.2D, 1.0D, 400.0D);
        calm.run(200.0D, null, new double[][]{{25.0D, 10.0D}}, false);
        boolean strayed = false;
        for (double[] frame : calm.frames) {
            strayed |= Math.hypot(frame[1], frame[2]) > 3.0D;
        }
        check(!strayed, "a calm window keeps the gaze on the aim");
    }

    private static void trackFollowsWithCatchUps() {
        double rate = 1.2D;
        Sim sim = new Sim(29L, 0.0D, 0.0D, 50.0D);
        sim.view.track(sim.time, 200, 4, 0.0D);
        sim.run(160.0D, t -> new double[]{rate * (t - 50.0D), 0.0D}, null, false);
        int from = 3 * 40;
        double worstError = 0.0D;
        List<Double> speeds = speeds(sim.frames, from);
        double mean = 0.0D;
        for (int frame = from; frame < sim.frames.size(); frame++) {
            double[] f = sim.frames.get(frame);
            worstError = Math.max(worstError, Math.abs(rate * (f[0] - 50.0D) - f[1]));
        }
        for (double speed : speeds) {
            mean += speed / speeds.size();
        }
        double variance = 0.0D;
        for (double speed : speeds) {
            variance += (speed - mean) * (speed - mean) / speeds.size();
        }
        double spread = Math.sqrt(variance) / mean;
        check(Math.abs(mean * 3.0D - rate) < 0.25D * rate, "pursuit keeps up on average: " + mean * 3.0D + " deg/tick for " + rate);
        check(worstError < 8.0D, "pursuit stays within 8 deg of a moving target, worst " + worstError);
        check(spread > 0.25D, "pursuit speed is never flat: coefficient of variation " + spread);
        check(!sim.view.tracking() || sim.time - 50.0D < 200.0D, "track runs for its ticks");
        sim.view.track(sim.time, 0, 4, 0.0D);
        check(!sim.view.tracking(), "track with 0 ticks cancels");
    }

    private static void trackAcquiresAFarTarget() {
        Sim sim = new Sim(31L, 0.0D, 0.0D, 50.0D);
        sim.view.track(sim.time, 80, 4, 0.0D);
        sim.run(60.0D, t -> new double[]{135.0D, 10.0D}, null, false);
        check(Math.abs(ViewMotion.wrap(sim.yaw - 135.0D)) < 3.5D && Math.abs(sim.pitch - 10.0D) < 3.5D,
                "a far track turns onto its target: " + sim.yaw + ", " + sim.pitch);
        double worst = 0.0D;
        for (int frame = 3; frame < sim.frames.size(); frame++) {
            worst = Math.max(worst, Math.abs(sim.frames.get(frame)[1] - sim.frames.get(frame - 3)[1]));
        }
        check(worst <= ViewMotion.MAX_SPEED + 2.0D * QUANTUM, "the acquiring turn respects the cap, worst " + worst);
    }

    private static void retrackKeepsTheMotion() {
        double rate = 1.0D;
        Sim sim = new Sim(37L, 0.0D, 0.0D, 50.0D);
        sim.view.track(sim.time, 30, 8, 0.0D);
        sim.run(28.0D, t -> new double[]{rate * (t - 50.0D), 0.0D}, null, false);
        double before = sim.frames.get(sim.frames.size() - 1)[1] - sim.frames.get(sim.frames.size() - 4)[1];
        sim.view.track(sim.time, 30, 8, 0.0D);
        sim.run(1.0D, t -> new double[]{rate * (t - 50.0D), 0.0D}, null, false);
        double after = sim.frames.get(sim.frames.size() - 1)[1] - sim.frames.get(sim.frames.size() - 4)[1];
        check(Math.abs(after - before) < 1.0D, "a re-sent track keeps its velocity: " + before + " then " + after);
    }

    private static void instantLook() {
        ViewMotion view = new ViewMotion();
        view.reseed(3L, ViewMotion.DEFAULT_SENSITIVITY);
        view.observe(350.0D, 0.0D);
        int length = view.look(0.0D, 10.0D, 20.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
        check(length == 0 && !view.turning(), "instant look has no turn");
        check(Math.abs(view.aimYaw() - 370.0D) < 1e-9 && view.aimPitch() == 20.0D, "instant aim takes the short way round: " + view.aimYaw());
        double[] out = view.evaluate(0.0D, (float) 370.0D, 20.0F, null, null, null, false, false);
        check(Math.abs(out[0] - 370.0D) < 1e-4 && Math.abs(out[1] - 20.0D) < 1e-4, "the view stays where an instant look put it");
    }

    private static void aimErrorStaysInsideTheCone() {
        SplittableRandom seeds = new SplittableRandom(41L);
        double widest = 0.0D;
        for (int index = 0; index < 1000; index++) {
            ViewMotion view = new ViewMotion();
            view.reseed(seeds.nextLong(), ViewMotion.DEFAULT_SENSITIVITY);
            view.observe(0.0D, 0.0D);
            view.look(0.0D, 40.0D, 10.0D, 0, ViewMotion.Style.PURSUIT, 2.0D, 0.0D, 0.0D);
            widest = Math.max(widest, Math.hypot(view.aimYaw() - 40.0D, view.aimPitch() - 10.0D));
        }
        check(widest <= 2.0D + 1e-9 && widest > 1.5D, "aim error stays inside its cone and uses it, widest " + widest);
    }

    private static void externalShiftIsFollowed() {
        Sim sim = new Sim(43L, 0.0D, 0.0D, 50.0D);
        sim.view.drift(sim.time, false, 1.2D, 0.0D, 0.0D);
        sim.look(40.0D, 0.0D, ViewMotion.Style.SACCADE);
        sim.run(2.0D, null, null, false);
        sim.yaw += 90.0D;
        sim.run(30.0D, null, null, false);
        check(Math.abs(sim.yaw - 130.0D) < 0.5D, "a teleport mid-turn shifts the turn with it: " + sim.yaw);
    }

    /** A camera placed by a teleport wanders round its new view, not back to where it was aimed before. */
    private static void teleportMovesTheCameraHome() {
        for (long seed = 300L; seed < 310L; seed++) {
            Sim sim = new Sim(seed, 10.0D, 4.0D, 80.0D);
            sim.view.reseed(seed, 0.25D);
            if (seed % 2L == 0L) {
                sim.view.look(sim.time, 10.0D, 4.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            }
            sim.view.drift(sim.time, true, 1.2D, 0.0D, 0.0D, true);
            sim.run(20.0D, null, null, false);
            sim.yaw += 70.0D;
            sim.pitch += 8.0D;
            double placedYaw = sim.yaw;
            double placedPitch = sim.pitch;
            double furthest = 0.0D;
            int from = sim.frames.size();
            sim.run(60.0D, null, null, false);
            for (int index = from; index < sim.frames.size(); index++) {
                double[] frame = sim.frames.get(index);
                furthest = Math.max(furthest, Math.hypot(frame[1] - placedYaw, frame[2] - placedPitch));
            }
            check(furthest < 5.0D, "a teleported camera stays near its new view, seed " + seed + " strays " + furthest);
            if (seed % 2L == 0L) {
                check(Math.abs(sim.view.aimYaw() - placedYaw) < 5.0D, "the aim follows a teleport, seed " + seed + ": " + sim.view.aimYaw());
            }
        }
    }

    private static void timingRanges() {
        ViewMotion view = new ViewMotion();
        view.reseed(99L, ViewMotion.DEFAULT_SENSITIVITY);
        boolean keys = true;
        boolean sprint = true;
        boolean hold = true;
        for (int index = 0; index < 500; index++) {
            int key = view.keyOffset();
            int delay = view.sprintDelay();
            int click = view.clickHold();
            keys &= key >= 0 && key <= 2;
            sprint &= delay >= 3 && delay <= 6;
            hold &= click >= 1 && click <= 3;
        }
        check(keys && sprint && hold, "key, sprint and click timing stay in their ranges");
    }

    private static void pointerLandsOffCentreAndDwells() {
        SplittableRandom seeds = new SplittableRandom(47L);
        double widest = 0.0D;
        double nearest = Double.MAX_VALUE;
        boolean dwells = true;
        for (int index = 0; index < 300; index++) {
            CursorMotion pointer = new CursorMotion();
            SplittableRandom random = new SplittableRandom(seeds.nextLong());
            pointer.place(seeds.nextDouble(0.0D, 640.0D), seeds.nextDouble(0.0D, 360.0D));
            double toX = seeds.nextDouble(0.0D, 640.0D);
            double toY = seeds.nextDouble(0.0D, 360.0D);
            int length = pointer.move(0.0D, toX, toY, 0, CursorMotion.LAND, random);
            double landed = Double.NaN;
            double[] point = null;
            for (int frame = 0; frame <= 3 * (length + 12); frame++) {
                double t = frame * FRAME;
                point = pointer.evaluate(t, false, random);
                if (Double.isNaN(landed) && !pointer.moving()) {
                    landed = t;
                    double miss = Math.hypot(point[0] - toX, point[1] - toY);
                    widest = Math.max(widest, miss);
                    nearest = Math.min(nearest, miss);
                }
                if (!Double.isNaN(landed)) {
                    boolean ready = pointer.dwelled(t);
                    dwells &= !(ready && t - landed < 2.4D - FRAME) && !(!ready && t - landed > 7.0D + FRAME);
                }
            }
        }
        check(widest <= CursorMotion.LAND + 1.0D, "the pointer lands within the scatter radius, widest " + widest);
        check(nearest > 0.0D, "the pointer never lands dead centre on every try");
        check(dwells, "a click waits 120 to 350 ms after the pointer lands");
    }

    private static void pointerIdleNudges() {
        double worstStill = 0.0D;
        double furthest = 0.0D;
        for (long seed = 0L; seed < 20L; seed++) {
            CursorMotion pointer = new CursorMotion();
            pointer.quantum(1.0D / 3.0D);
            SplittableRandom random = new SplittableRandom(seed);
            pointer.place(100.0D, 100.0D);
            List<double[]> frames = new ArrayList<>();
            for (int frame = 0; frame < 3 * 400; frame++) {
                double[] point = pointer.evaluate(frame * FRAME, true, random);
                frames.add(new double[]{frame, point[0], point[1]});
                furthest = Math.max(furthest, Math.hypot(point[0] - 100.0D, point[1] - 100.0D));
            }
            worstStill = Math.max(worstStill, longestStill(frames, 1));
        }
        check(worstStill <= 0.5D, "a resting pointer is never pixel-still for more than 0.5 s, worst " + worstStill);
        check(furthest <= CursorMotion.IDLE_BOUND + 2.5D, "idle nudges stay near the landing point, furthest " + furthest);
    }

    private static void pointerDurationsFollowFitts() {
        SplittableRandom seeds = new SplittableRandom(53L);
        List<Double> near = new ArrayList<>();
        List<Double> far = new ArrayList<>();
        for (int index = 0; index < 200; index++) {
            near.add(Reach.POINTER.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 20.0D, 0.0D, 0, Double.MAX_VALUE, new SplittableRandom(seeds.nextLong())).get(0).end());
            far.add(Reach.POINTER.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 300.0D, 0.0D, 0, Double.MAX_VALUE, new SplittableRandom(seeds.nextLong())).get(0).end());
        }
        check(median(near) * 50.0D >= 180.0D && median(near) * 50.0D <= 300.0D, "a 20-unit pointer move takes about a quarter second: " + median(near) * 50.0D);
        check(median(far) > 1.8D * median(near), "a 300-unit move takes much longer: " + median(far) * 50.0D);
        Stroke slowed = Reach.POINTER.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 20.0D, 0.0D, 14, Double.MAX_VALUE, new SplittableRandom(1L)).get(0);
        check(slowed.end() >= 14.0D, "requested ticks are a minimum for the primary: " + slowed.end());
        Stroke quick = Reach.POINTER.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 300.0D, 0.0D, 2, Double.MAX_VALUE, new SplittableRandom(1L)).get(0);
        check(quick.end() > 6.0D, "a request shorter than Fitts keeps the Fitts time: " + quick.end());
        Stroke turn = Reach.LOOK.plan(Stroke.Kind.AIM, 0.0D, 0.0D, 0.0D, 30.0D, 0.0D, 16, ViewMotion.MAX_SPEED, new SplittableRandom(2L)).get(0);
        check(turn.end() >= 16.0D, "a look's requested ticks slow it down: " + turn.end());
    }

    private static void projection() {
        double[] centre = ViewMotion.project(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 70.0D, 16.0D / 9.0D, 0.0D, 0.0D, 10.0D);
        check(Math.abs(centre[0] - 0.5D) < 1e-9 && Math.abs(centre[1] - 0.5D) < 1e-9 && Math.abs(centre[2] - 10.0D) < 1e-9, "a point straight ahead projects to the centre");
        double[] behind = ViewMotion.project(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 70.0D, 16.0D / 9.0D, 0.0D, 0.0D, -10.0D);
        check(behind[2] < 0.0D, "a point behind has negative depth");
        double[] right = ViewMotion.project(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 70.0D, 16.0D / 9.0D, -2.0D, 0.0D, 10.0D);
        check(right[0] > 0.5D, "west of a south-facing camera is screen right");
        double[] up = ViewMotion.project(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 70.0D, 16.0D / 9.0D, 0.0D, 2.0D, 10.0D);
        check(up[1] < 0.5D, "up is toward the top of the frame");
        double[] edge = ViewMotion.project(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 90.0D, 1.0D, 0.0D, 10.0D, 10.0D);
        check(Math.abs(edge[1]) < 1e-9, "a point at half the vertical fov lands on the top edge");
        double[] west = ViewMotion.project(0.0D, 0.0D, 0.0D, 90.0D, 0.0D, 70.0D, 1.0D, -10.0D, 0.0D, 0.0D);
        check(Math.abs(west[0] - 0.5D) < 1e-9 && west[2] > 0.0D, "yaw 90 faces west");
        double[] aim = ViewMotion.angles(-1.0D, -1.0D, 0.0D);
        check(Math.abs(aim[0] - 90.0D) < 1e-9 && Math.abs(aim[1] - 45.0D) < 1e-9, "angles toward a lower west point are yaw 90 pitch 45");
    }
    /** Moving frames from {@code from}: the first frame whose view differs from the one before, or -1. */
    private static int firstMove(List<double[]> frames, int from) {
        for (int frame = Math.max(1, from); frame < frames.size(); frame++) {
            double[] a = frames.get(frame - 1);
            double[] b = frames.get(frame);
            if (a[1] != b[1] || a[2] != b[2]) {
                return frame;
            }
        }
        return -1;
    }

    private static void openingMovesAtOnce() {
        double latest = 0.0D;
        double worstStill = 0.0D;
        Set<Integer> starts = new HashSet<>();
        for (long seed = 500L; seed < 540L; seed++) {
            Sim sim = new Sim(seed, 20.0D, 6.0D, 80.0D);
            sim.view.reseed(seed, 0.35D);
            sim.run(30.0D, null, null, false);
            int from = sim.frames.size();
            sim.view.opening(sim.time);
            sim.run(14.0D, null, null, false);
            int first = firstMove(sim.frames, from);
            latest = Math.max(latest, first < 0 ? 1.0D : (first - from) / 60.0D);
            starts.add(first - from);
            worstStill = Math.max(worstStill, longestStill(sim.frames.subList(from - 1, sim.frames.size()), 1));
        }
        check(latest <= 0.12D, "a clip's first frames already move: the view moves within 0.12 s of the capture start, latest " + latest);
        check(worstStill <= 0.6D, "the opening 0.7 s holds still for at most 0.6 s, worst " + worstStill);
        check(starts.size() >= 4, "openings do not share one rhythm: " + starts.size() + " distinct first-move frames");
    }

    private static void landedTurnSettles() {
        int settled = 0;
        int cases = 0;
        double largest = 0.0D;
        for (long seed = 600L; seed < 640L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 0.0D, 60.0D);
            sim.view.reseed(seed, 0.35D);
            sim.run(8.0D, null, null, false);
            sim.look(20.0D + (seed % 5L) * 20.0D, 4.0D, ViewMotion.Style.SACCADE);
            while (sim.view.turning()) {
                sim.run(FRAME, null, null, false);
            }
            double[] landed = sim.frames.get(sim.frames.size() - 1);
            int from = sim.frames.size();
            sim.run(8.0D, null, null, false);
            cases++;
            int first = firstMove(sim.frames, from);
            if (first >= 0 && first - from <= 21) {
                settled++;
                double travel = 0.0D;
                for (double[] frame : sim.frames.subList(from, Math.min(sim.frames.size(), from + 24))) {
                    travel = Math.max(travel, Math.hypot(frame[1] - landed[1], frame[2] - landed[2]));
                }
                largest = Math.max(largest, travel);
            }
        }
        check(settled >= cases * 0.8D, "a landed turn settles with a small correction within 0.35 s: " + settled + " of " + cases);
        check(largest <= 1.2D, "the settle after a turn is small, largest " + largest);
    }

    /** Runs of moving frames (a one-frame gap inside a run is a count boundary, not a stop), as {start, length}. */
    private static List<int[]> motionRuns(List<double[]> frames) {
        List<int[]> runs = new ArrayList<>();
        int start = -1;
        int gap = 0;
        for (int frame = 1; frame < frames.size(); frame++) {
            double[] a = frames.get(frame - 1);
            double[] b = frames.get(frame);
            boolean moving = a[1] != b[1] || a[2] != b[2];
            if (moving) {
                if (start < 0) {
                    start = frame;
                }
                gap = 0;
            } else if (start >= 0 && ++gap > 1) {
                runs.add(new int[]{start, frame - gap - start + 1});
                start = -1;
                gap = 0;
            }
        }
        return runs;
    }

    private static void restingHandReaims() {
        int long_ = 0;
        double seconds = 0.0D;
        double moving = 0.0D;
        double total = 0.0D;
        for (long seed = 700L; seed < 720L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 3.0D, 100.0D);
            sim.view.reseed(seed, 0.35D);
            sim.run(300.0D, null, null, false);
            seconds += 15.0D;
            for (int[] run : motionRuns(sim.frames)) {
                long_ += run[1] >= 18 ? 1 : 0;
                moving += run[1];
            }
            total += sim.frames.size();
        }
        check(long_ / seconds >= 0.15D, "a resting hand makes slow re-aims of 0.3 s and more, " + long_ / seconds + " a second");
        check(moving / total >= 0.3D, "a resting hand is moving at least 30 percent of the time, " + moving / total);
    }

    private static void idleMovesInWholeCounts() {
        int chains = 0;
        for (double sensitivity : new double[]{0.25D, 0.45D}) {
            for (long seed = 740L; seed < 760L; seed++) {
                Sim sim = new Sim(seed, 0.0D, 3.0D, 100.0D);
                sim.view.reseed(seed, sensitivity);
                sim.run(200.0D, null, null, false);
                List<Double> speeds = speeds(sim.frames, 1);
                // A sparse step is one moving frame followed by 2 to 5 still frames and then another moving frame.
                int sparse = 0;
                int index = 0;
                while (index < speeds.size()) {
                    if (speeds.get(index) == 0.0D) {
                        index++;
                        continue;
                    }
                    int still = 0;
                    int next = index + 1;
                    while (next < speeds.size() && speeds.get(next) == 0.0D) {
                        still++;
                        next++;
                    }
                    boolean step = next < speeds.size() && still >= 2 && still <= 5;
                    sparse = step ? sparse + 1 : 0;
                    chains += sparse == 4 ? 1 : 0;
                    index = next;
                }
            }
        }
        check(chains <= 8, "idle never creeps one count every few frames for long (4 sparse steps in a row): " + chains + " in 8000 s");
    }

    private static void watchedSubjectIsFollowed() {
        double worstMean = 0.0D;
        for (long seed = 800L; seed < 815L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 5.0D, 100.0D);
            sim.view.reseed(seed, 0.35D);
            sim.view.look(sim.time, 0.0D, 5.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            double begin = sim.time;
            double error = 0.0D;
            int count = 0;
            int frames = (int) Math.round(200.0D * 3.0D);
            for (int index = 0; index < frames; index++) {
                double t = sim.time + FRAME;
                sim.focus = new double[]{0.12D * (t - begin), 5.0D + 0.02D * (t - begin)};
                sim.time = t;
                sim.frame(null, null, false);
                if (index > 120) {
                    error += Math.hypot(sim.yaw - sim.focus[0], sim.pitch - sim.focus[1]);
                    count++;
                }
            }
            worstMean = Math.max(worstMean, error / count);
        }
        check(worstMean < 3.0D, "a resting view watches its subject: mean error to a subject drifting 2.4 deg/s stays under 3 deg, worst " + worstMean);
        Sim away = new Sim(820L, 0.0D, 5.0D, 100.0D);
        away.view.look(away.time, 0.0D, 5.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
        away.focus = new double[]{40.0D, 5.0D};
        away.run(100.0D, null, null, false);
        check(Math.abs(away.yaw) < 4.0D, "a subject far off the view does not pull it round: " + away.yaw);
    }

    private static void closingTailStaysSmall() {
        double largest = 0.0D;
        double worstQuiet = 0.0D;
        for (long seed = 850L; seed < 880L; seed++) {
            Sim sim = new Sim(seed, 0.0D, 3.0D, 100.0D);
            sim.view.reseed(seed, 0.35D);
            sim.view.look(sim.time, 0.0D, 3.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
            sim.view.drift(sim.time, true, 1.2D, 0.9D, 0.0D);
            double end = sim.time + 40.0D;
            sim.view.closing(end);
            sim.run(40.0D - 12.0D, null, new double[][]{{15.0D, 8.0D}}, false);
            double[] at = sim.frames.get(sim.frames.size() - 1);
            int from = sim.frames.size();
            sim.run(12.0D, null, new double[][]{{15.0D, 8.0D}}, false);
            for (double[] frame : sim.frames.subList(from, sim.frames.size())) {
                largest = Math.max(largest, Math.hypot(frame[1] - at[1], frame[2] - at[2]));
            }
            worstQuiet = Math.max(worstQuiet, longestStill(sim.frames.subList(from - 1, sim.frames.size()), 1));
        }
        check(largest <= 2.0D, "nothing big starts in the last 0.6 s of a clip, largest " + largest);
        check(worstQuiet <= 0.6D, "the closing tail is not frozen either, worst still " + worstQuiet);
    }

    /** A filming camera following a framing point that rests, moves at 15 deg/s for a second, then rests. */
    private static Sim filmed(long seed, java.util.function.DoubleFunction<double[]> path) {
        Sim sim = new Sim(seed, 0.0D, 8.0D, 100.0D);
        sim.view.reseed(seed, 0.35D);
        sim.view.look(sim.time, 0.0D, 8.0D, 0, ViewMotion.Style.INSTANT, 0.0D, 0.0D, 0.0D);
        sim.view.drift(sim.time, true, 1.2D, 0.0D, 0.0D, true);
        sim.view.film(sim.time, 400, 11, 0.0D);
        sim.run(160.0D, path, null, false);
        return sim;
    }

    private static void filmFollowsWithoutHolds() {
        double worstQuiet = 0.0D;
        double worstSame = 0.0D;
        double worstError = 0.0D;
        boolean flat = false;
        for (long seed = 900L; seed < 915L; seed++) {
            Sim sim = filmed(seed, t -> {
                double since = t - 140.0D;
                double yaw = since <= 0.0D ? 0.0D : since >= 20.0D ? 15.0D : 0.75D * since;
                return new double[]{yaw, 8.0D};
            });
            worstQuiet = Math.max(worstQuiet, longestQuiet(sim.frames, 15, 0.05D));
            int same = 0;
            for (int frame = 1; frame < sim.frames.size(); frame++) {
                double[] a = sim.frames.get(frame - 1);
                double[] b = sim.frames.get(frame);
                same += a[1] == b[1] && a[2] == b[2] ? 1 : 0;
            }
            worstSame = Math.max(worstSame, same / (double) sim.frames.size());
            double[] last = sim.frames.get(sim.frames.size() - 1);
            worstError = Math.max(worstError, Math.hypot(last[1] - 15.0D, last[2] - 8.0D));
            flat |= constantRun(speeds(sim.frames, 1), 15);
        }
        check(worstSame <= 0.02D, "a filming camera never repeats its view between frames, worst share " + worstSame);
        check(worstQuiet <= 0.3D, "a filming camera is never quiet, worst " + worstQuiet);
        check(worstError <= 4.5D, "a filming camera ends framed on where the subject came to rest, worst " + worstError);
        check(!flat, "a filming camera never pans at one speed for 15 frames");
    }

    /**
     * Whether {@code length} frames in a row move faster than 0.1 deg a frame with every speed inside 8 percent (at
     * least 0.033 deg, half a 1080p pixel) of their mean: a pan at one speed. A smooth speed-up is not one.
     */
    private static boolean constantRun(List<Double> speeds, int length) {
        for (int start = 0; start + length <= speeds.size(); start++) {
            double low = Double.MAX_VALUE;
            double high = 0.0D;
            double sum = 0.0D;
            for (int index = start; index < start + length; index++) {
                low = Math.min(low, speeds.get(index));
                high = Math.max(high, speeds.get(index));
                sum += speeds.get(index);
            }
            double mean = sum / length;
            if (low > 0.1D && high - mean <= Math.max(0.08D * mean, 0.033D) && mean - low <= Math.max(0.08D * mean, 0.033D)) {
                return true;
            }
        }
        return false;
    }

    private static void filmReframesInsideTheCatch() {
        double worst = 0.0D;
        for (long seed = 930L; seed < 945L; seed++) {
            Sim sim = filmed(seed, t -> new double[]{t >= 120.0D ? 5.0D : 0.0D, 8.0D});
            double[] last = sim.frames.get(sim.frames.size() - 1);
            worst = Math.max(worst, Math.abs(last[1] - 5.0D));
        }
        check(worst <= 3.6D, "a subject that steps 5 deg off the framing is reframed, worst error " + worst);
    }

    private static void pointerArcs() {
        int bowed = 0;
        for (long seed = 960L; seed < 1000L; seed++) {
            CursorMotion pointer = new CursorMotion();
            SplittableRandom random = new SplittableRandom(seed);
            pointer.place(100.0D, 200.0D);
            int length = pointer.move(0.0D, 300.0D, 200.0D, 0, 0.0D, random);
            double widest = 0.0D;
            for (int frame = 0; frame <= 3 * length; frame++) {
                double[] point = pointer.evaluate(frame * FRAME, false, random);
                widest = Math.max(widest, Math.abs(point[1] - 200.0D));
            }
            bowed += widest >= 6.0D ? 1 : 0;
        }
        check(bowed >= 32, "a 200-unit pointer stroke arcs at least 6 units off the straight line: " + bowed + " of 40");
    }
}
