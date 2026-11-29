package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.engine.preference.PlayerPreferenceData;
import art.arcane.adapt.gameplay.Fixtures;
import org.bukkit.DyeColor;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DemoScopeTest {
    private static final BoundingBox PLATE = new BoundingBox(-15, 40, -60, 16, 73, 11);

    @Test
    void theFirstPlayerWithoutTheQaPrefixAndTheQaPrefixOwnDemoState() {
        Fixtures.claimStudioActor("AQABot7");
        Fixtures.claimStudioActor("Magic_Psycho");
        Fixtures.claimStudioActor("Steve");
        assertThat(Fixtures.studioActor()).isEqualTo("Magic_Psycho");
        assertThat(DemoScope.ownsDemoState("Magic_Psycho")).isTrue();
        assertThat(DemoScope.ownsDemoState("Steve")).isFalse();
        assertThat(DemoScope.ownsDemoState("AQAOpponent")).isTrue();
        assertThat(DemoScope.ownsDemoState("AQABot7")).isTrue();
    }

    @Test
    void everyOtherPlayerIsLeftAlone() {
        assertThat(DemoScope.ownsDemoState("Steve")).isFalse();
        assertThat(DemoScope.ownsDemoState("magic_psycho")).isFalse();
        assertThat(DemoScope.ownsDemoState("Magic_Psycho2")).isFalse();
        assertThat(DemoScope.ownsDemoState("Not_Magic_Psycho")).isFalse();
        assertThat(DemoScope.ownsDemoState("aqaClient")).isFalse();
        assertThat(DemoScope.ownsDemoState("")).isFalse();
        assertThat(DemoScope.ownsDemoState(null)).isFalse();
    }

    @Test
    void nodesInsideThePlateBoxAreInScope() {
        assertThat(DemoScope.contains(PLATE, 0, 56, 0)).isTrue();
        assertThat(DemoScope.contains(PLATE, -15, 40, -60)).isTrue();
        assertThat(DemoScope.contains(PLATE, 15, 72, 10)).isTrue();
    }

    @Test
    void nodesBesideOrBeyondThePlateAreOutOfScope() {
        assertThat(DemoScope.contains(PLATE, 16, 56, 0)).isFalse();
        assertThat(DemoScope.contains(PLATE, -16, 56, 0)).isFalse();
        assertThat(DemoScope.contains(PLATE, 0, 56, -61)).isFalse();
        assertThat(DemoScope.contains(PLATE, 0, 56, 11)).isFalse();
        assertThat(DemoScope.contains(PLATE, 0, 39, 0)).isFalse();
        assertThat(DemoScope.contains(PLATE, 0, 73, 0)).isFalse();
    }

    @Test
    void theSearchSphereReachesEveryCornerOfTheBox() {
        double radius = DemoScope.searchRadius(PLATE);
        double cornerX = PLATE.getMaxX() - PLATE.getCenterX();
        double cornerY = PLATE.getMaxY() - PLATE.getCenterY();
        double cornerZ = PLATE.getMaxZ() - PLATE.getCenterZ();
        assertThat(radius).isEqualTo(Math.sqrt(cornerX * cornerX + cornerY * cornerY + cornerZ * cornerZ));
    }

    @Test
    void clearingARosterDropsItsLatticeRunesAndServantChannel() {
        GolemRoster roster = new GolemRoster();
        roster.addLattice(new GolemRune(GolemRuneType.SWIFTNESS, 1));
        roster.addLattice(new GolemRune(GolemRuneType.MIGHT, 2));
        roster.setServantChannel(DyeColor.BLUE.name());

        DemoScope.clearRoster(roster);

        assertThat(roster.lattice()).isEmpty();
        assertThat(roster.servantChannel()).isEmpty();
    }

    @Test
    void resettingStoredPreferencesTouchesOnlyTheNamedAdaptationsThatHoldValues() {
        PlayerPreferenceData data = new PlayerPreferenceData();
        data.set("adapt:golem/gatherer_core", "absorb-orbs", "OFF");
        data.set("adapt:agility/wall_jump", "sound", "OFF");

        List<String> reset = DemoScope.resetStored(data, List.of("adapt:golem/gatherer_core", "adapt:golem/guardian_core"));

        assertThat(reset).containsExactly("adapt:golem/gatherer_core");
        assertThat(data.get("adapt:golem/gatherer_core", "absorb-orbs")).isNull();
        assertThat(data.get("adapt:agility/wall_jump", "sound")).isEqualTo("OFF");
    }
}
