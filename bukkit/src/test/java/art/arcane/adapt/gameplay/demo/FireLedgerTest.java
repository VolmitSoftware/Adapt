package art.arcane.adapt.gameplay.demo;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class FireLedgerTest {
    private static final String DASH = "adapt:agility_swords/ability_1";
    private final AtomicLong tick = new AtomicLong(40L);
    private final Map<UUID, Map<String, Long>> readyAt = new ConcurrentHashMap<>();
    private final UUID player = UUID.randomUUID();

    @Test
    void everyCooldownMarkCountsAndKeepsTheTickOfTheLastOne() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);
        ledger.put(DASH, 1_000L);
        tick.set(57L);
        ledger.put(DASH, 2_000L);

        assertThat(ledger.fires(DASH)).isEqualTo(new FireLedger.Fires(2, 57L));
        assertThat(ledger.get(DASH)).isEqualTo(2_000L);
        assertThat(readyAt.get(player)).isSameAs(ledger);
    }

    /** One event can run an ability once per mob it hits, all in one tick. */
    @Test
    void anAbilityTracedWithAOneMillisecondCooldownIsReadyAgainInTheSameTick() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);

        for (int run = 1; run <= 1_000; run++) {
            ledger.put(DASH, System.currentTimeMillis() + 1L);

            assertThat(ledger.get(DASH)).as("ready after run %s", run).isLessThanOrEqualTo(System.currentTimeMillis());
        }
        assertThat(ledger.fires(DASH)).isEqualTo(new FireLedger.Fires(1_000, 40L));
        assertThat(ledger.get(DASH)).as("0 reads as never fired").isPositive();
    }

    @Test
    void aRealCooldownKeepsItsStamp() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);
        long ready = System.currentTimeMillis() + 5_000L;

        ledger.put(DASH, ready);

        assertThat(ledger.get(DASH)).isEqualTo(ready);
    }

    @Test
    void anAdaptationThatNeverFiredHasNoFires() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);

        assertThat(ledger.fires(DASH)).isEqualTo(FireLedger.Fires.NONE);
    }

    @Test
    void installKeepsRunningCooldownsWithoutCountingThemAsFires() {
        Map<String, Long> running = new ConcurrentHashMap<>();
        running.put(DASH, 9_000L);
        readyAt.put(player, running);

        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);

        assertThat(ledger.get(DASH)).isEqualTo(9_000L);
        assertThat(ledger.fires(DASH).count()).isZero();
    }

    @Test
    void reinstallReturnsTheSameLedgerSoTheResetCanReportItsFires() {
        FireLedger first = FireLedger.install(readyAt, player, tick::get);
        first.put(DASH, 1_000L);
        first.put(DASH, 1_001L);

        FireLedger second = FireLedger.install(readyAt, player, tick::get);

        assertThat(second).isSameAs(first);
        assertThat(second.resetFires()).isEqualTo(2);
    }

    @Test
    void resetReportsHowManyFiresItCleared() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);
        ledger.put(DASH, 1L);
        ledger.put("adapt:pickaxe_rift/ability_2", 1L);
        ledger.put(DASH, 2L);

        assertThat(ledger.resetFires()).isEqualTo(3);
        assertThat(ledger.resetFires()).isZero();
    }

    /** MutationEngine drops a player's map on any quit once it is empty, which would lose the counts mid-take. */
    @Test
    void theQuitSweepKeepsAnEmptyLedger() {
        FireLedger ledger = FireLedger.install(readyAt, player, tick::get);
        ledger.put(DASH, 1L);
        ledger.clear();

        readyAt.computeIfPresent(player, (UUID ignored, Map<String, Long> times) -> times.isEmpty() ? null : times);

        assertThat(readyAt.get(player)).isSameAs(ledger);
        assertThat(ledger.fires(DASH).count()).isEqualTo(1);
    }
}
