package art.arcane.adapt.gameplay.demo;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WalkInPlannerTest {
    private static final float SOUTH = 0f;
    private static final float NORTH = 180f;
    private static final WalkInPlanner.Ground FLAT = (int x, int y, int z) -> y == 64;

    @Test
    void aRequestedSpotFarEnoughOutIsKept() {
        WalkInPlanner.Spot requested = new WalkInPlanner.Spot(0, 64, -8);

        assertThat(WalkInPlanner.ahead(0.5, 0.5, NORTH, requested, 6.0)).isEqualTo(requested);
    }

    @Test
    void aNearSpotIsPushedOutAlongTheActorsBearingToIt() {
        assertThat(WalkInPlanner.ahead(0.5, 0.5, SOUTH, new WalkInPlanner.Spot(0, 64, -2), 6.0)).isEqualTo(new WalkInPlanner.Spot(0, 64, -6));
        assertThat(WalkInPlanner.ahead(0.5, 0.5, SOUTH, new WalkInPlanner.Spot(2, 64, 0), 6.0)).isEqualTo(new WalkInPlanner.Spot(6, 64, 0));
    }

    @Test
    void aSpotUnderTheActorIsPushedOutAlongItsFacing() {
        assertThat(WalkInPlanner.ahead(0.5, 0.5, NORTH, new WalkInPlanner.Spot(0, 64, 0), 6.0)).isEqualTo(new WalkInPlanner.Spot(0, 64, -6));
    }

    @Test
    void aStandableSpotIsUsedAsItIs() {
        WalkInPlanner.Spot requested = new WalkInPlanner.Spot(0, 64, -3);

        assertThat(WalkInPlanner.plan(requested, FLAT, WalkInPlanner.SEARCH_RADIUS)).contains(requested);
    }

    @Test
    void groundThatIsNotStandableIsSkipped() {
        WalkInPlanner.Ground floorAt63 = (int x, int y, int z) -> y == 63;

        assertThat(WalkInPlanner.plan(new WalkInPlanner.Spot(0, 64, 10), floorAt63, WalkInPlanner.SEARCH_RADIUS))
                .contains(new WalkInPlanner.Spot(0, 63, 10));
    }

    @Test
    void theSearchFindsTheNearestStandableGroundWithinItsRadius() {
        WalkInPlanner.Ground farOnly = (int x, int y, int z) -> y == 64 && z >= 14;
        WalkInPlanner.Spot requested = new WalkInPlanner.Spot(0, 64, 0);

        assertThat(WalkInPlanner.plan(requested, farOnly, 12)).isEmpty();
        assertThat(WalkInPlanner.plan(requested, farOnly, WalkInPlanner.SEARCH_RADIUS)).contains(new WalkInPlanner.Spot(0, 64, 14));
    }

    @Test
    void noStandableGroundGivesNothing() {
        WalkInPlanner.Ground none = (int x, int y, int z) -> false;

        assertThat(WalkInPlanner.plan(new WalkInPlanner.Spot(0, 64, 10), none, WalkInPlanner.SEARCH_RADIUS)).isEmpty();
    }

    @Test
    void facingPointsTheMobAtTheActor() {
        assertThat(WalkInPlanner.facing(0, 0, 0, 10)).isCloseTo(SOUTH, within(0.01f));
        assertThat(WalkInPlanner.facing(0, 0, 0, -10)).isCloseTo(NORTH, within(0.01f));
        assertThat(WalkInPlanner.facing(0, 0, -10, 0)).isCloseTo(90f, within(0.01f));
    }

    @Test
    void walkInFieldsUnescapeQuotesAScenarioEscapedTwice() {
        assertThat(WalkIns.fields("{attributes:[{id:\\\"minecraft:attack_damage\\\",base:0d}]}"))
                .isEqualTo("attributes:[{id:\"minecraft:attack_damage\",base:0d}]");
        assertThat(WalkIns.fields(" {attributes:[{id:\"minecraft:attack_damage\",base:0d}]} "))
                .isEqualTo("attributes:[{id:\"minecraft:attack_damage\",base:0d}]");
        assertThat(WalkIns.fields("{}")).isEmpty();
    }
}
