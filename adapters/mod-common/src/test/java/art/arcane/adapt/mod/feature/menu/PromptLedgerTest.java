package art.arcane.adapt.mod.feature.menu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptLedgerTest {
    private final UUID viewer = UUID.randomUUID();
    private final PromptLedger<String> ledger = new PromptLedger<>();
    private final List<String> events = new ArrayList<>();

    private int open(String name) {
        return ledger.open(viewer, (String value) -> events.add(name + "=" + value), () -> events.add(name + " cancelled"));
    }

    @Test
    void confirmAnswersOnce() {
        int token = open("a");
        assertTrue(ledger.answer(viewer, token, false, "7"));
        assertFalse(ledger.answer(viewer, token, false, "8"));
        assertFalse(ledger.answer(viewer, token, true, "8"));
        assertEquals(List.of("a=7"), events);
    }

    @Test
    void cancelRunsOnlyTheCancel() {
        int token = open("a");
        assertTrue(ledger.answer(viewer, token, true, "ignored"));
        assertEquals(List.of("a cancelled"), events);
    }

    @Test
    void aNewPromptCancelsTheOneItReplaces() {
        int first = open("a");
        int second = open("b");
        assertEquals(List.of("a cancelled"), events);
        assertFalse(ledger.answer(viewer, first, false, "1"));
        assertTrue(ledger.answer(viewer, second, false, "2"));
        assertEquals(List.of("a cancelled", "b=2"), events);
    }

    @Test
    void anotherViewerCannotAnswer() {
        int token = open("a");
        assertFalse(ledger.answer(UUID.randomUUID(), token, false, "1"));
        assertTrue(ledger.answer(viewer, token, false, "2"));
        assertEquals(List.of("a=2"), events);
    }

    @Test
    void forgottenPromptsRunNothing() {
        int token = open("a");
        ledger.forget(viewer);
        assertFalse(ledger.answer(viewer, token, false, "1"));
        assertTrue(events.isEmpty());
    }

    @Test
    void anAnswerMayOpenTheNextPrompt() {
        List<Integer> reopened = new ArrayList<>();
        int token = ledger.open(viewer, (String value) -> reopened.add(open("retry")), () -> events.add("cancelled"));
        assertTrue(ledger.answer(viewer, token, false, "bad"));
        assertTrue(events.isEmpty());
        assertTrue(ledger.answer(viewer, reopened.get(0), false, "5"));
        assertEquals(List.of("retry=5"), events);
    }
}
