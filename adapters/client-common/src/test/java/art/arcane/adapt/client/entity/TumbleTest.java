package art.arcane.adapt.client.entity;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TumbleTest {
    private static final float EPSILON = 1.0E-4F;

    private static Vector3f flight(float heading) {
        return new Vector3f((float) Math.sin(heading), 0.0F, (float) Math.cos(heading));
    }

    @Test
    void theSpriteStandsInTheVerticalPlaneOfTheFlightAtEveryHeadingAndSpin() {
        for (float heading = -3.0F; heading <= 3.0F; heading += 0.5F) {
            for (float spin = 0.0F; spin < 360.0F; spin += 15.0F) {
                Quaternionf turn = Tumble.orientation(heading, spin);
                Vector3f normal = turn.transform(new Vector3f(0.0F, 0.0F, 1.0F));
                assertEquals(0.0F, normal.y, EPSILON, "sprite normal stays horizontal");
                assertEquals(0.0F, normal.dot(flight(heading)), EPSILON, "flight lies in the sprite plane");
            }
        }
    }

    @Test
    void fromBehindTheSpriteIsEdgeOn() {
        float heading = 0.7F;
        Quaternionf turn = Tumble.orientation(heading, 0.0F);
        Vector3f right = turn.transform(new Vector3f(1.0F, 0.0F, 0.0F));
        Vector3f up = turn.transform(new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f lateral = new Vector3f(flight(heading)).cross(0.0F, 1.0F, 0.0F);
        assertEquals(0.0F, right.dot(lateral), EPSILON);
        assertEquals(0.0F, up.dot(lateral), EPSILON);
        assertEquals(1.0F, right.dot(flight(heading)), EPSILON, "sprite right, where the axe head sits, leads the flight");
    }

    @Test
    void theSpinAxisIsHorizontalAcrossTheFlightAndTheTopGoesForward() {
        float heading = -1.2F;
        Vector3f lateral = new Vector3f(flight(heading)).cross(0.0F, 1.0F, 0.0F).normalize();
        Quaternionf base = Tumble.orientation(heading, 0.0F);
        Quaternionf turned = Tumble.orientation(heading, 40.0F);
        Quaternionf delta = new Quaternionf(turned).mul(new Quaternionf(base).conjugate());
        Vector3f axis = new Vector3f(delta.x, delta.y, delta.z).normalize();
        assertEquals(1.0F, Math.abs(axis.dot(lateral)), EPSILON);
        Vector3f top = Tumble.orientation(heading, 90.0F).transform(new Vector3f(0.0F, 1.0F, 0.0F));
        assertEquals(1.0F, top.dot(flight(heading)), EPSILON, "a quarter turn tips the top forward");
    }

    @Test
    void theSpinTurnsAboutTheSpriteCentre() {
        Vector3f lowCorner = new Vector3f(-0.5F, -0.5F, 0.0F);
        Vector3f highCorner = new Vector3f(0.5F, 0.5F, 0.0F);
        for (float spin = 0.0F; spin < 360.0F; spin += 30.0F) {
            Quaternionf turn = Tumble.orientation(0.4F, spin);
            Vector3f middle = turn.transform(new Vector3f(lowCorner)).add(turn.transform(new Vector3f(highCorner))).mul(0.5F);
            assertEquals(0.0F, middle.length(), EPSILON);
        }
    }

    /** Server spin of {@code rate} a tick; packet k is processed at the first frame after {@code k + delay[k]}. */
    private static float[] run(Tumble.Track track, float rate, float[] delay, int landTick, float frame, float until) {
        int frames = (int) (until / frame);
        float[] shown = new float[frames];
        int seen = 0;
        for (int index = 0; index < frames; index++) {
            float now = index * frame;
            while (seen + 1 < delay.length && seen + 1 + delay[seen + 1] <= now) {
                seen++;
            }
            int served = Math.min(seen, landTick);
            float synced = (served * rate) % 360.0F;
            track.frame(now, synced < 0.0F ? synced + 360.0F : synced, seen < landTick, 0.0F);
            shown[index] = track.spin();
        }
        return shown;
    }

    private static float[] steps(float[] shown) {
        float[] steps = new float[shown.length - 1];
        for (int index = 1; index < shown.length; index++) {
            steps[index - 1] = Tumble.wrapDegrees(shown[index] - shown[index - 1]);
        }
        return steps;
    }

    @Test
    void steadyPacketsGiveAnEvenTurnEveryFrame() {
        float[] delay = new float[40];
        float[] steps = steps(run(new Tumble.Track(), 60.0F, delay, 40, 1.0F / 3.0F, 12.0F));
        for (int index = 24; index < steps.length; index++) {
            assertEquals(20.0F, steps[index], 2.0F, "frame " + index);
        }
    }

    @Test
    void latePacketsAndBunchedPacketsNeverTurnTheItemBackOrLurch() {
        float[] delay = new float[40];
        for (int index = 0; index < delay.length; index++) {
            delay[index] = new float[] {0.1F, 0.7F, 0.2F, 0.95F, 0.0F, 0.5F, 0.9F, 0.15F}[index % 8];
        }
        float[] steps = steps(run(new Tumble.Track(), 72.0F, delay, 40, 0.3F, 12.0F));
        for (int index = 24; index < steps.length; index++) {
            assertTrue(steps[index] > 0.0F, "frame " + index + " turned back " + steps[index]);
            assertTrue(steps[index] < 72.0F * 0.3F * 2.0F, "frame " + index + " lurched " + steps[index]);
        }
    }

    @Test
    void theSpinWrapsTheShortWayAndRunsBackwardWhenTheServerDoes() {
        float[] delay = new float[40];
        float[] steps = steps(run(new Tumble.Track(), -45.0F, delay, 40, 0.25F, 10.0F));
        for (int index = 24; index < steps.length; index++) {
            assertEquals(-11.25F, steps[index], 1.5F, "frame " + index);
        }
    }

    @Test
    void aLandedItemComesToRestWithoutTurningBack() {
        float[] delay = new float[40];
        float[] shown = run(new Tumble.Track(), 60.0F, delay, 10, 0.25F, 16.0F);
        float[] steps = steps(shown);
        for (int index = 0; index < steps.length; index++) {
            assertTrue(steps[index] >= 0.0F, "frame " + index + " turned back " + steps[index]);
        }
        assertEquals(shown[shown.length - 1], shown[shown.length - 8], EPSILON);
    }

    @Test
    void anItemThatNeverSpinsIsNotTumbled() {
        Tumble.Track track = new Tumble.Track();
        track.frame(0.0F, 0.0F, true, 0.0F);
        track.frame(1.0F, 0.0F, true, 0.0F);
        assertFalse(track.spins());
        track.frame(2.0F, 30.0F, true, 0.0F);
        assertTrue(track.spins());
    }

    @Test
    void theHeadingTurnsSmoothlyAndHoldsWhenTheItemStops() {
        Tumble.Track track = new Tumble.Track();
        track.frame(0.0F, 0.0F, true, (float) Math.toRadians(170.0D));
        float before = (float) Math.toDegrees(track.heading(0.0F));
        track.frame(0.5F, 0.0F, true, (float) Math.toRadians(-170.0D));
        float after = (float) Math.toDegrees(track.heading(0.0F));
        assertTrue(after > before && after < before + 20.0F, "turns the short way through 180, a part at a time");
        track.frame(1.0F, 0.0F, false, Float.NaN);
        assertEquals(after, (float) Math.toDegrees(track.heading(0.0F)), 1.0E-3F);
    }
}
