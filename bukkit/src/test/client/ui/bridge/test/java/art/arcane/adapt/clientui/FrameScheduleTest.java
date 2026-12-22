package art.arcane.adapt.clientui;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Plain JVM checks for {@link FrameSchedule}. Run from the bridge folder:
 * {@code javac -d /tmp/fs common/java/art/arcane/adapt/clientui/FrameSchedule.java test/java/art/arcane/adapt/clientui/FrameScheduleTest.java && java -ea -cp /tmp/fs art.arcane.adapt.clientui.FrameScheduleTest}
 */
public final class FrameScheduleTest {
    private static final double TICK_MS = 50.0;
    private static int passed;

    private FrameScheduleTest() {
    }

    public static void main(String[] args) {
        indexIsPerTickTimesTickPlusK();
        partialsAreEvenSteps();
        twentyFpsRendersOneFramePerTickAtZero();
        fastLoopDropsNothing();
        slowLoopDuplicatesMissedTicksAndCountsThem();
        firstPlanBeforeAnyTickIsEmpty();
        ticksBeforeTheFirstRenderMoveTheStartInsteadOfDuplicating();
        tickCapStopsTheTake();
        lowerLimitEndsTheTakeOnThatTick();
        unrenderedTickAtStopIsNotCounted();
        starvedFramesCountAsDropped();
        rejectsFpsThatIsNotAMultipleOfTwenty();
        rejectsNonPositiveCap();
        System.out.println("FrameScheduleTest: " + passed + " passed, 0 failed");
    }

    private static void indexIsPerTickTimesTickPlusK() {
        FrameSchedule schedule = new FrameSchedule(60, 100);
        for (long tick = 0; tick < 5; tick++) {
            schedule.tickBegan();
            FrameSchedule.Plan plan = schedule.plan();
            check(plan != null, "a begun tick yields a plan");
            check(plan.tick() == tick, "plan tick " + plan.tick() + " != " + tick);
            for (int k = 0; k < 3; k++) {
                check(plan.index(k) == 3 * tick + k, "frame index " + plan.index(k) + " != " + (3 * tick + k));
            }
            check(plan.duplicates() == 0, "no duplicates on a steady loop");
        }
        check(schedule.frames() == 15 && schedule.ticks() == 5, "5 ticks give 15 frames");
        pass();
    }

    private static void lowerLimitEndsTheTakeOnThatTick() {
        FrameSchedule schedule = new FrameSchedule(60, 400);
        for (int tick = 0; tick < 10; tick++) {
            schedule.tickBegan();
            schedule.plan();
        }
        schedule.limit(14);
        check(!schedule.full(), "a limit ahead of the take leaves it running");
        for (int tick = 0; tick < 10; tick++) {
            schedule.tickBegan();
            schedule.plan();
        }
        check(schedule.full() && schedule.ticks() == 14, "the take ends on the limited tick, got " + schedule.ticks());
        FrameSchedule late = new FrameSchedule(60, 400);
        for (int tick = 0; tick < 10; tick++) {
            late.tickBegan();
            late.plan();
        }
        late.limit(4);
        check(late.full() && late.ticks() == 10, "a limit behind the take ends it where it is, got " + late.ticks());
        late.limit(900);
        check(late.ticksLimit() == 10, "a limit never rises past the cap or reopens a finished take");
        pass();
    }

    private static void partialsAreEvenSteps() {
        FrameSchedule schedule = new FrameSchedule(60, 10);
        schedule.tickBegan();
        FrameSchedule.Plan plan = schedule.plan();
        check(plan.perTick() == 3, "60 fps is 3 frames per tick");
        check(plan.partial(0) == 0.0F, "k=0 partial 0");
        check(Math.abs(plan.partial(1) - 1.0F / 3.0F) < 1e-7, "k=1 partial 1/3");
        check(Math.abs(plan.partial(2) - 2.0F / 3.0F) < 1e-7, "k=2 partial 2/3");
        check(Math.abs(plan.step() - 1.0F / 3.0F) < 1e-7, "frame step is 1/3 tick");
        pass();
    }

    private static void twentyFpsRendersOneFramePerTickAtZero() {
        FrameSchedule schedule = new FrameSchedule(20, 10);
        schedule.tickBegan();
        FrameSchedule.Plan plan = schedule.plan();
        check(plan.perTick() == 1 && plan.partial(0) == 0.0F && plan.index(0) == 0, "20 fps is one frame at partial 0");
        pass();
    }

    private static void fastLoopDropsNothing() {
        Simulation run = simulate(new FrameSchedule(60, 400), 400, 7L, 3.0, 6.0);
        check(run.dropped == 0, "a loop with 3 to 6 ms frames drops nothing, dropped " + run.dropped);
        run.verify();
        pass();
    }

    private static void slowLoopDuplicatesMissedTicksAndCountsThem() {
        Simulation run = simulate(new FrameSchedule(60, 400), 400, 11L, 15.0, 45.0);
        check(run.dropped > 0, "a loop with 15 to 45 ms frames must miss ticks");
        check(run.dropped % 3 == 0, "a missed tick duplicates all 3 of its frames, dropped " + run.dropped);
        check(run.dropped == run.duplicateIndices.size(), "dropped " + run.dropped + " != duplicated " + run.duplicateIndices.size());
        run.verify();
        pass();
    }

    private static void firstPlanBeforeAnyTickIsEmpty() {
        FrameSchedule schedule = new FrameSchedule(60, 10);
        check(schedule.plan() == null, "no tick, no frames");
        check(schedule.frames() == 0 && schedule.dropped() == 0, "nothing counted before the first tick");
        pass();
    }

    private static void ticksBeforeTheFirstRenderMoveTheStartInsteadOfDuplicating() {
        FrameSchedule schedule = new FrameSchedule(60, 10);
        schedule.tickBegan();
        schedule.tickBegan();
        FrameSchedule.Plan plan = schedule.plan();
        check(plan.tick() == 0 && plan.duplicates() == 0, "the first rendered tick is tick 0 with no repeats");
        check(schedule.leading() == 1 && schedule.dropped() == 0, "the unrendered opening tick is skipped, not dropped");
        schedule.tickBegan();
        schedule.tickBegan();
        check(schedule.plan().duplicates() == 3 && schedule.dropped() == 3, "a missed tick after the start still duplicates");
        pass();
    }

    private static void tickCapStopsTheTake() {
        FrameSchedule schedule = new FrameSchedule(60, 4);
        for (int tick = 0; tick < 10; tick++) {
            schedule.tickBegan();
            schedule.plan();
        }
        check(schedule.ticks() == 4 && schedule.frames() == 12, "cap of 4 ticks gives 12 frames, got " + schedule.frames());
        check(schedule.full(), "schedule reports full at the cap");
        check(schedule.plan() == null, "no plan after the cap");
        pass();
    }

    private static void unrenderedTickAtStopIsNotCounted() {
        FrameSchedule schedule = new FrameSchedule(60, 10);
        schedule.tickBegan();
        schedule.plan();
        schedule.tickBegan();
        check(schedule.ticks() == 1 && schedule.frames() == 3, "a tick that never reached a render is not part of the take");
        pass();
    }

    private static void starvedFramesCountAsDropped() {
        FrameSchedule schedule = new FrameSchedule(60, 10);
        schedule.tickBegan();
        schedule.plan();
        schedule.duplicated(1);
        check(schedule.dropped() == 1 && schedule.frames() == 3, "a frame that could not be read is a duplicate, not a lost index");
        pass();
    }

    private static void rejectsFpsThatIsNotAMultipleOfTwenty() {
        for (int fps : new int[]{0, 25, 30, 50, -60}) {
            try {
                new FrameSchedule(fps, 10);
                throw new AssertionError("fps " + fps + " accepted");
            } catch (IllegalArgumentException expected) {
                // rejected as required
            }
        }
        pass();
    }

    private static void rejectsNonPositiveCap() {
        try {
            new FrameSchedule(60, 0);
            throw new AssertionError("tick cap 0 accepted");
        } catch (IllegalArgumentException expected) {
            // rejected as required
        }
        pass();
    }

    /** Drives the schedule like Minecraft.runTick: wall-clock ticks (at most 10 per loop), then one render burst. */
    private static Simulation simulate(FrameSchedule schedule, int ticks, long seed, double minFrameMs, double maxFrameMs) {
        SplittableRandom random = new SplittableRandom(seed);
        Simulation run = new Simulation(schedule);
        double now = 0.0;
        double residual = 0.0;
        double last = 0.0;
        while (!schedule.full()) {
            residual += (now - last) / TICK_MS;
            last = now;
            int due = (int) residual;
            residual -= due;
            for (int index = 0; index < Math.min(10, due); index++) {
                schedule.tickBegan();
            }
            FrameSchedule.Plan plan = schedule.plan();
            if (plan == null) {
                now += 0.25;
                continue;
            }
            run.take(plan);
            for (int k = 0; k < plan.perTick(); k++) {
                now += minFrameMs + random.nextDouble() * (maxFrameMs - minFrameMs);
            }
            check(now < ticks * TICK_MS * 4, "simulation did not finish");
        }
        run.dropped = schedule.dropped();
        return run;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void pass() {
        passed++;
    }

    private static final class Simulation {
        private final FrameSchedule schedule;
        private final List<Long> indices = new ArrayList<>();
        private final List<Long> duplicateIndices = new ArrayList<>();
        private final List<Float> partials = new ArrayList<>();
        private long dropped;

        private Simulation(FrameSchedule schedule) {
            this.schedule = schedule;
        }

        private void take(FrameSchedule.Plan plan) {
            for (int index = plan.duplicates(); index > 0; index--) {
                long duplicate = plan.index(0) - index;
                indices.add(duplicate);
                duplicateIndices.add(duplicate);
            }
            for (int k = 0; k < plan.perTick(); k++) {
                indices.add(plan.index(k));
                partials.add(plan.partial(k));
            }
        }

        private void verify() {
            check(indices.size() == schedule.frames(), "emitted " + indices.size() + " frames, schedule says " + schedule.frames());
            check(schedule.frames() == 3L * schedule.ticks(), "frames must be 3 x ticks");
            for (int index = 0; index < indices.size(); index++) {
                check(indices.get(index) == index, "frame " + index + " has index " + indices.get(index));
            }
            for (int index = 0; index < partials.size(); index++) {
                float expected = (index % 3) / 3.0F;
                check(Math.abs(partials.get(index) - expected) < 1e-7, "rendered frame " + index + " partial " + partials.get(index));
            }
        }
    }
}
