package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FxClientArgsTest {
    @Test
    void anOversizedFrameKeepsTheFirstEntriesWithTheirTextCut() {
        Map<String, String> values = new LinkedHashMap<>();
        for (int index = 0; index < FxArgs.MAX_ENTRIES + 8; index++) {
            values.put("text" + index, "x".repeat(FxArgs.MAX_TEXT * 4));
        }

        FxArgs args = FxClient.args(values);

        assertEquals(FxArgs.MAX_ENTRIES, args.names().size());
        assertTrue(args.names().stream().allMatch((String name) -> args.text(name, "").length() == FxArgs.MAX_TEXT));
    }

    @Test
    void aMalformedFrameDropsTheBrokenEntriesAndKeepsTheRest() {
        Map<String, String> values = new HashMap<>();
        values.put("", "1");
        values.put("n".repeat(FxArgs.MAX_TEXT + 1), "2");
        values.put("missing", null);
        values.put(null, "3");
        values.put("split", "a".repeat(FxArgs.MAX_TEXT - 1) + "😀");
        values.put("power", "1.5");

        FxArgs args = FxClient.args(values);

        assertEquals(2, args.names().size());
        assertEquals(1.5D, args.number("power", 0D));
        assertEquals("a".repeat(FxArgs.MAX_TEXT - 1), args.text("split", ""));
    }
}
