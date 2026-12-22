package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.cues.CueSet;
import art.arcane.adapt.client.fx.cues.SkillCues;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CueRuntimeTest {
    private static final Vec3 HERE = new Vec3(10.0D, 64.0D, 10.0D);

    private static CueInstance oneShot(Id cue, Vec3 at, int entityId) {
        return new CueInstance(cue, null, at, entityId, 0, FxArgs.EMPTY);
    }

    @Test
    void aCodedCueFadesOutWhenItsLifetimeEnds() {
        CueSet cues = new CueSet("fxtest");
        cues.cue("settle", 8, (CueKit k) -> {
        });
        cues.timed("hold", 8, (CueKit k) -> {
        });

        assertTrue(CueRuntime.fadesOut(Id.adapt("fxtest/settle"), false));
        assertTrue(CueRuntime.fadesOut(Id.adapt("fxtest/hold"), false));
    }

    @Test
    void aHardCueEndsOnItsLastTickUnlessAttached() {
        new CueSet("fxtest").hard("flash", 3, (CueKit k) -> {
        });

        assertFalse(CueRuntime.fadesOut(Id.adapt("fxtest/flash"), false));
        assertTrue(CueRuntime.fadesOut(Id.adapt("fxtest/flash"), true));
    }

    @Test
    void theProtectedChronosShadesStillEndOnTheirLastTick() {
        SkillCues.registerAll();

        assertFalse(CueRuntime.fadesOut(Id.adapt("chronos/rewind_trace"), false));
        assertFalse(CueRuntime.fadesOut(Id.adapt("chronos/echo_strike"), false));
    }

    @Test
    void aRestartedCueReplacesTheFadeOfItsLastRunOnTheSameEntity() {
        Id cue = Id.adapt("fxtest/pulse");
        CueInstance older = oneShot(cue, null, 42);
        older.release();

        assertTrue(CueRuntime.supersedes(oneShot(cue, null, 42), older));
        assertFalse(CueRuntime.supersedes(oneShot(cue, null, 43), older));
        assertFalse(CueRuntime.supersedes(oneShot(Id.adapt("fxtest/other"), null, 42), older));
    }

    @Test
    void aRestartedCueReplacesTheFadeOfItsLastRunAtTheSameSpot() {
        Id cue = Id.adapt("fxtest/pulse");
        CueInstance older = oneShot(cue, HERE, FxFrame.NO_ENTITY);
        older.release();

        assertTrue(CueRuntime.supersedes(oneShot(cue, HERE.add(0.5D, 0.0D, 0.0D), FxFrame.NO_ENTITY), older));
        assertFalse(CueRuntime.supersedes(oneShot(cue, HERE.add(3.0D, 0.0D, 0.0D), FxFrame.NO_ENTITY), older));
    }

    @Test
    void aCueStillDrawingIsNeverReplaced() {
        Id cue = Id.adapt("fxtest/pulse");

        assertFalse(CueRuntime.supersedes(oneShot(cue, null, 42), oneShot(cue, null, 42)));
    }
}
