package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldStatesTest {
    private static final FxArgs ARGS = FxArgs.builder().number("factor", 4.0D).color("color", new Rgb(10, 20, 30))
        .text("label", "a|b:c").build();

    @Test
    void fieldStateRoundTrips() {
        FieldState state = new FieldState(FieldSpec.Shape.CYLINDER, 3.5D, 7.0D, ARGS);
        assertEquals(state, FieldState.decode(state.encode()));
        assertEquals(FieldState.NONE, FieldState.decode(FieldState.NONE.encode()));
    }

    @Test
    void brokenFieldStateIsNone() {
        assertSame(FieldState.NONE, FieldState.decode(""));
        assertSame(FieldState.NONE, FieldState.decode(null));
        assertSame(FieldState.NONE, FieldState.decode("CONE|1|1|"));
        assertSame(FieldState.NONE, FieldState.decode("DOME|x|1|"));
        assertSame(FieldState.NONE, FieldState.decode("DOME|1|1|!!!"));
    }

    @Test
    void anchorStateRoundTripsKeysWithSeparators() {
        AnchorState state = new AnchorState(Id.adapt("chronos/time_bottle"), "world|1:2:3",
            new FxCue(Id.adapt("chronos/clock"), ARGS), 120L, AnchorState.FOREVER, true, "");
        AnchorState decoded = AnchorState.decode(state.encode());
        assertEquals(state, decoded);
        assertEquals(state.cue(), AnchorState.decodeCue(state.encodeCue()));
    }

    @Test
    void anchorExpiryAndArgs() {
        AnchorState state = new AnchorState(Id.adapt("c"), "k", FxCue.of(Id.adapt("cue")), 10L, 50L, false, "");
        assertFalse(state.expired(49L));
        assertTrue(state.expired(50L));
        assertEquals(ARGS, state.withArgs(ARGS).cue().args());
        assertEquals(state, AnchorState.decode(state.encode()));
    }

    @Test
    void anchorStateKeepsItsItem() {
        byte[] item = "{id:\"minecraft:clock\",count:1}".getBytes(StandardCharsets.UTF_8);
        AnchorState state = new AnchorState(Id.adapt("c"), "k#1", FxCue.of(Id.adapt("cue")), 10L, 50L, true,
            AnchorState.encodeItem(item));
        AnchorState decoded = AnchorState.decode(state.encode());
        assertEquals(state, decoded);
        assertArrayEquals(item, decoded.itemData());
        assertNull(new AnchorState(Id.adapt("c"), "k", FxCue.of(Id.adapt("cue")), 1L, 2L, true, "").itemData());
    }

    @Test
    void brokenAnchorStateIsNull() {
        assertNull(AnchorState.decode("nonsense"));
        assertNull(AnchorState.decode(null));
        assertNull(AnchorState.decodeCue("no-separator"));
        assertNull(AnchorState.decodeCue(""));
    }
}
