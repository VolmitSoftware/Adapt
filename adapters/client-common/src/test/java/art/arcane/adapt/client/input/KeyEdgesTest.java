package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.client.ShiftChord;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyEdgesTest {
    private static final int WALL_JUMP = 0;
    private static final int TURN_AHEAD = 1;
    private static final boolean[] ON_SHIFT = {true, false};
    private static final boolean[] NEEDS_SHIFT = {false, true};
    private static final boolean[] NO_SHIFT = {false, false};

    @Test
    void aPlainShiftHoldReleasesNormally() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(true, false), ON_SHIFT, NEEDS_SHIFT, true);
        assertTrue(edges.pressed(WALL_JUMP));
        edges.update(states(false, false), ON_SHIFT, NEEDS_SHIFT, false);
        assertTrue(edges.released(WALL_JUMP));
    }

    @Test
    void aShiftHoldUsedAsModifierDoesNotRelease() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(true, false), ON_SHIFT, NEEDS_SHIFT, true);
        assertTrue(edges.pressed(WALL_JUMP));
        edges.update(states(true, true), ON_SHIFT, NEEDS_SHIFT, true);
        assertTrue(edges.pressed(TURN_AHEAD));
        assertTrue(edges.modifierHold());
        edges.update(states(true, false), ON_SHIFT, NEEDS_SHIFT, true);
        assertTrue(edges.released(TURN_AHEAD));
        edges.update(states(false, false), ON_SHIFT, NEEDS_SHIFT, false);
        assertFalse(edges.released(WALL_JUMP));
        assertFalse(edges.down(WALL_JUMP));
        assertFalse(edges.modifierHold());
    }

    @Test
    void theNextHoldAfterAModifierHoldReleasesAgain() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(true, true), ON_SHIFT, NEEDS_SHIFT, true);
        edges.update(states(false, false), ON_SHIFT, NEEDS_SHIFT, false);
        edges.update(states(true, false), ON_SHIFT, NEEDS_SHIFT, true);
        edges.update(states(false, false), ON_SHIFT, NEEDS_SHIFT, false);
        assertTrue(edges.released(WALL_JUMP));
    }

    @Test
    void aScreenOpeningLetsGoOfHeldKeysOnce() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(false, true), ON_SHIFT, NO_SHIFT, false);
        edges.hold(ON_SHIFT);
        assertTrue(edges.released(TURN_AHEAD));
        assertFalse(edges.down(TURN_AHEAD));
        edges.hold(ON_SHIFT);
        assertFalse(edges.released(TURN_AHEAD));
        edges.rebase(states(false, false));
        assertFalse(edges.pressed(TURN_AHEAD));
        assertFalse(edges.released(TURN_AHEAD));
    }

    @Test
    void aKeyStillHeldWhenTheScreenClosesPressesNothing() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(false, true), ON_SHIFT, NO_SHIFT, false);
        edges.hold(ON_SHIFT);
        edges.rebase(states(false, true));
        assertFalse(edges.pressed(TURN_AHEAD));
        assertTrue(edges.down(TURN_AHEAD));
    }

    @Test
    void aScreenOpeningDuringAModifierHoldKeepsTheShiftReleaseSwallowed() {
        KeyEdges edges = new KeyEdges(2);
        edges.update(states(true, true), ON_SHIFT, NEEDS_SHIFT, true);
        edges.hold(ON_SHIFT);
        assertFalse(edges.released(WALL_JUMP));
        assertTrue(edges.released(TURN_AHEAD));
        assertFalse(edges.modifierHold());
    }

    @Test
    void exactlyOneOfAPlainBindingAndItsShiftTwinFires() {
        assertTrue(ShiftChord.selects(KeyModifier.NONE, false, false, false, false));
        assertFalse(ShiftChord.selects(KeyModifier.NONE, true, false, false, true));
        assertTrue(ShiftChord.selects(KeyModifier.SHIFT, true, false, false, false));
        assertFalse(ShiftChord.selects(KeyModifier.SHIFT, false, false, false, false));
        assertTrue(ShiftChord.selects(KeyModifier.NONE, true, false, false, false));
        assertTrue(ShiftChord.held(KeyModifier.CONTROL, false, true, false));
        assertFalse(ShiftChord.held(KeyModifier.NONE, true, true, true));
    }

    @Test
    void wallJumpAndSlideFollowSneaksDefaultKey() {
        assertEquals("key.keyboard.left.shift", VanillaKeys.defaultName(VanillaAction.SNEAK));
        assertEquals("key.keyboard.space", VanillaKeys.defaultName(VanillaAction.JUMP));
        assertEquals("key.mouse.left", VanillaKeys.defaultName(VanillaAction.ATTACK));
    }

    @Test
    void aDoubleTapSlotFiresOnlyOnTheSecondPressInTheWindow() {
        KeyEdges edges = new KeyEdges(2);
        edges.doubleTap(TURN_AHEAD, true);
        assertFalse(tap(edges));
        edges.update(states(false, false), ON_SHIFT, NO_SHIFT, false);
        assertTrue(tap(edges));
        edges.update(states(false, false), ON_SHIFT, NO_SHIFT, false);
        assertFalse(tap(edges));
    }

    @Test
    void aDoubleTapSlotForgetsAFirstTapOutsideTheWindow() {
        KeyEdges edges = new KeyEdges(2);
        edges.doubleTap(TURN_AHEAD, true);
        assertFalse(tap(edges));
        for (int tick = 0; tick < KeyEdges.DOUBLE_TAP_TICKS; tick++) {
            edges.update(states(false, false), ON_SHIFT, NO_SHIFT, false);
        }
        assertFalse(tap(edges));
        edges.update(states(false, false), ON_SHIFT, NO_SHIFT, false);
        assertTrue(tap(edges));
    }

    @Test
    void aPlainSlotFiresOnEveryPress() {
        KeyEdges edges = new KeyEdges(2);
        assertTrue(tap(edges));
        edges.update(states(false, false), ON_SHIFT, NO_SHIFT, false);
        assertTrue(tap(edges));
    }

    private static boolean tap(KeyEdges edges) {
        edges.update(states(false, true), ON_SHIFT, NO_SHIFT, false);
        return edges.pressed(TURN_AHEAD);
    }

    private static boolean[] states(boolean wallJump, boolean turnAhead) {
        return new boolean[] {wallJump, turnAhead};
    }
}
