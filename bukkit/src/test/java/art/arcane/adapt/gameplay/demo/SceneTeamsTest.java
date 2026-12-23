package art.arcane.adapt.gameplay.demo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SceneTeamsTest {
    @ParameterizedTest
    @ValueSource(strings = {"scenarios/abilities/axes.json#blocking-3", "scenarios/abilities/blocking.json#brewing-3"})
    void anAbilityThatSparesTeamMatesMeetsAnOpponentOnAnotherTeam(String sceneKey) {
        assertThat(SceneTeams.of(true, sceneKey)).isNotEqualTo(SceneTeams.of(false, sceneKey));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"sheets/taming.json#adapt:tame/health_regeneration", "scenarios/abilities/blocking.json#swords-2"})
    void theSecondPlayerOtherwiseSharesTheActorsTeam(String sceneKey) {
        assertThat(SceneTeams.of(true, sceneKey)).isEqualTo(SceneTeams.of(false, sceneKey));
    }
}
