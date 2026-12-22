package art.arcane.adapt.gameplay.demo;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeFormatTest {
    @Test
    void headerCarriesTheRefundGolemAndNearestFieldsTheStudioPolls() {
        assertThat(ProbeFormat.header(2, 1, 3.456D)).isEqualTo("ADAPT_QA DEMO PROBE refunds=2 golems=1 nearest=3.46");
    }

    @Test
    void headerNamesNoGolemWhenNoneIsLoaded() {
        assertThat(ProbeFormat.header(0, 0, null)).isEqualTo("ADAPT_QA DEMO PROBE refunds=0 golems=0 nearest=none");
    }

    @Test
    void nearReplyCarriesOnlyTheNearestField() {
        assertThat(ProbeFormat.near(2.5D)).isEqualTo("ADAPT_QA DEMO NEAR nearest=2.50");
        assertThat(ProbeFormat.near(null)).isEqualTo("ADAPT_QA DEMO NEAR nearest=none");
    }

    @Test
    void nearestIsTheSmallestDistanceOrNullWhenThereIsNone() {
        assertThat(ProbeFormat.nearest(List.of(6.1D, 2.4D, 9D))).isEqualTo(2.4D);
        assertThat(ProbeFormat.nearest(List.of())).isNull();
    }

    @Test
    void nearestUsesTheRootLocaleForTheDecimalPoint() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            assertThat(ProbeFormat.near(2.5D)).isEqualTo("ADAPT_QA DEMO NEAR nearest=2.50");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void levelsListOnlyTheAdaptationsTheActorHasLearned() {
        Map<String, Integer> levels = new LinkedHashMap<>();
        levels.put("adapt:golem/animus_binding", 5);
        levels.put("adapt:golem/copper_frame", 0);
        levels.put("adapt:golem/runic_augments", 3);

        assertThat(ProbeFormat.levels(levels)).isEqualTo(" | levels adapt:golem/animus_binding=5 adapt:golem/runic_augments=3");
    }

    @Test
    void levelsKeepTheMarkerWhenNothingIsLearned() {
        assertThat(ProbeFormat.levels(Map.of("adapt:golem/copper_frame", 0))).isEqualTo(" | levels");
    }

    @Test
    void golemLineUsesOneDecimalAndTheRootLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            assertThat(ProbeFormat.golem("COPPER", "WORK", "[GATHERER]", -1279.44, 56D, 5116.86, false))
                .isEqualTo(" | golem COPPER WORK cores=[GATHERER] at=-1279.4,56.0,5116.9 dormant=false");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void firedCountCarriesTheCountAndTheTickOfTheLastFire() {
        assertThat(ProbeFormat.firedCount("adapt:agility_swords/ability_1", 3, 1204L))
            .isEqualTo("ADAPT_QA DEMO FIRED_COUNT adapt:agility_swords/ability_1 count=3 last=1204");
        assertThat(ProbeFormat.firedCount("adapt:agility_swords/ability_1", 0, null))
            .isEqualTo("ADAPT_QA DEMO FIRED_COUNT adapt:agility_swords/ability_1 count=0 last=none");
    }

    @Test
    void countBlocksPutsThePredicateLast() {
        assertThat(ProbeFormat.countBlocks(4, 27, "minecraft:oak_log[axis=y]"))
            .isEqualTo("ADAPT_QA DEMO COUNT_BLOCKS count=4 volume=27 predicate=minecraft:oak_log[axis=y]");
    }

    @Test
    void entityReplyCarriesTheMatchCountAndTheJsonArray() {
        assertThat(ProbeFormat.entity(1, "[{\"type\":\"minecraft:zombie\"}]"))
            .isEqualTo("ADAPT_QA DEMO ENTITY count=1 [{\"type\":\"minecraft:zombie\"}]");
    }

    @Test
    void resetProbesNamesWhatItCleared() {
        assertThat(ProbeFormat.resetProbes("Actor", 2, 5, 1))
            .isEqualTo("ADAPT_QA DEMO RESET_PROBES Actor fires=2 scores=5 tags=1 storage=cleared");
    }

    @Test
    void walkinGivesThePlateRelativeSpawnWithTwoDecimalsInTheRootLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            assertThat(ProbeFormat.walkin("foe", "0b0c", "minecraft:zombie", 4.5, 0, -11.5, true, "target"))
                .isEqualTo("ADAPT_QA DEMO WALKIN foe uuid=0b0c type=minecraft:zombie at=4.50,0.00,-11.50 moved=true goal=target");
        } finally {
            Locale.setDefault(previous);
        }
    }
}
