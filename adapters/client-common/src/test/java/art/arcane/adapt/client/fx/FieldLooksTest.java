package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldLooksTest {
    private static final Id SMOKE = Id.adapt("smoke");
    private static final Map<Id, Id> TABLE = Map.of(SMOKE, Id.adapt("stealth/smoke_field"));

    @Test
    void aNamedLookWinsOverTheStyleLook() {
        FxArgs args = FxArgs.builder().id("look", Id.adapt("nether/skull_flask")).build();

        assertEquals(Id.adapt("nether/skull_flask"), FieldLooks.look(SMOKE, args, TABLE));
    }

    @Test
    void aFieldWithoutALookTakesItsStyleLook() {
        assertEquals(Id.adapt("stealth/smoke_field"), FieldLooks.look(SMOKE, FxArgs.EMPTY, TABLE));
    }

    @Test
    void aFieldOfAnUnlistedStyleShowsTheEdgeRingNeverAShell() {
        assertEquals(FieldLooks.EDGE, FieldLooks.look(Id.adapt("field"), FxArgs.EMPTY, TABLE));
    }

    @Test
    void aFieldWithAlphaZeroAndNoLookIsLeftToItsAbility() {
        assertNull(FieldLooks.look(SMOKE, FxArgs.builder().number("alpha", 0.0D).build(), TABLE));
    }

    @Test
    void lookArgumentsCarryTheFieldSize() {
        FieldState state = new FieldState(FieldSpec.Shape.CYLINDER, 3.5D, 1.5D,
                FxArgs.builder().number("radius", 1.0D).flag("allies", true).build());

        FxArgs args = FieldLooks.args(state);

        assertEquals(3.5D, args.number("radius", 0.0D));
        assertEquals(1.5D, args.number("height", 0.0D));
        assertEquals("CYLINDER", args.text("shape", ""));
        assertTrue(args.flag("allies"));
    }

    @Test
    void aLookIsTintedByTheSkillItsPathNames() {
        assertEquals(Id.adapt("brewing"), FieldLooks.skill(Id.adapt("brewing/brew_cloud")));
        assertNull(FieldLooks.skill(FieldLooks.EDGE));
    }

    @Test
    void aFieldCanNameTheSharedVolumeAsItsLookAndItTakesNoSkillTint() {
        FxArgs args = FxArgs.builder().id("look", FieldLooks.VOLUME).number("alpha", 0.45D).build();

        assertEquals(FieldLooks.VOLUME, FieldLooks.look(SMOKE, args, TABLE));
        assertNull(FieldLooks.skill(FieldLooks.VOLUME));
    }

    @Test
    void theShippedTableGivesEveryFieldStyleALook() throws IOException {
        Map<Id, Id> table;
        try (InputStream stream = FieldLooksTest.class.getResourceAsStream("/assets/adapt/adapt_fx/fields.json")) {
            assertNotNull(stream);
            table = FieldLooks.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        for (String style : new String[] {"field", "smoke", "steam_pool", "stasis", "time_field", "rift_gate", "tide_dome"}) {
            assertNotNull(table.get(Id.adapt(style)), style);
        }
    }
}
