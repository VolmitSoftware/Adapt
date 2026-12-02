package art.arcane.adapt.mod.fidelity.world;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TickScaleLedgerTest {
    private final TickScaleLedger<String> ledger = new TickScaleLedger<>(16.0D);

    private int total(String key, int naturalTicks) {
        int runs = 0;
        for (int tick = 0; tick < naturalTicks; tick++) {
            runs += ledger.advance(key);
        }
        return runs;
    }

    @Test
    void unscaledTargetRunsOncePerTick() {
        assertEquals(1, ledger.advance("a"));
        assertEquals(1.0D, ledger.factor("a"));
        assertFalse(ledger.scaled("a"));
    }

    @Test
    void wholeFactorRunsThatManyTicks() {
        ledger.set("a", 4.0D, 10);
        assertEquals(40, total("a", 10));
        assertFalse(ledger.scaled("a"));
        assertEquals(1, ledger.advance("a"));
    }

    @Test
    void fractionalFactorRunsFloorOfProduct() {
        ledger.set("a", 2.5D, 0);
        assertEquals(25, total("a", 10));
        ledger.set("b", 0.25D, 0);
        assertEquals(25, total("b", 100));
        ledger.set("c", 1.0D / 3.0D, 0);
        assertEquals(33, total("c", 99));
    }

    @Test
    void zeroFactorFreezesUntilExpiry() {
        ledger.set("a", 0.0D, 5);
        assertEquals(0, total("a", 5));
        assertFalse(ledger.scaled("a"));
        assertEquals(1, ledger.advance("a"));
    }

    @Test
    void slowFactorSkipsTicks() {
        ledger.set("a", 0.5D, 0);
        assertEquals(0, ledger.advance("a"));
        assertEquals(1, ledger.advance("a"));
        assertEquals(0, ledger.advance("a"));
        assertEquals(1, ledger.advance("a"));
    }

    @Test
    void factorIsCappedAndNegativeFreezes() {
        assertEquals(16.0D, ledger.set("a", 1000.0D, 3));
        assertEquals(48, total("a", 3));
        assertEquals(0.0D, ledger.set("b", -2.0D, 3));
        assertEquals(0.0D, ledger.set("c", Double.NaN, 3));
        assertEquals(1.0D, new TickScaleLedger<String>(0.5D).cap());
    }

    @Test
    void factorOfOneClearsTheEntry() {
        ledger.set("a", 3.0D, 10);
        ledger.set("a", 1.0D, 10);
        assertFalse(ledger.scaled("a"));
        assertTrue(ledger.isEmpty());
    }

    @Test
    void replacingKeepsRunningTotalExact() {
        ledger.set("a", 2.0D, 0);
        assertEquals(10, total("a", 5));
        ledger.set("a", 4.0D, 5);
        assertEquals(4.0D, ledger.factor("a"));
        assertEquals(20, total("a", 5));
        assertFalse(ledger.scaled("a"));
    }

    @Test
    void remainingCountsDownAndForeverStays() {
        ledger.set("a", 2.0D, 3);
        assertEquals(3, ledger.remaining("a"));
        ledger.advance("a");
        assertEquals(2, ledger.remaining("a"));
        ledger.set("b", 2.0D, 0);
        total("b", 10000);
        assertTrue(ledger.scaled("b"));
        assertEquals(0, ledger.remaining("missing"));
    }

    @Test
    void sweepDropsGoneTargets() {
        ledger.set("keep", 2.0D, 0);
        ledger.set("gone", 2.0D, 0);
        List<String> removed = ledger.sweep((String key) -> key.equals("gone"));
        assertEquals(List.of("gone"), removed);
        assertEquals(1, ledger.size());
    }
}
