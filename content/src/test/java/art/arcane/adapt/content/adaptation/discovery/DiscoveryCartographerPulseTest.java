package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

class DiscoveryCartographerPulseTest {
  private static final WorldRef WORLD = mock(WorldRef.class);

  @Test
  void theDefaultPulseLooksForTheStructuresOfTheDimensionYouAreIn() {
    assertThat(DiscoveryCartographerPulse.searchedType(DiscoveryPreferences.Structures.DEFAULT, Environment.NORMAL))
        .isEqualTo(DiscoveryStructures.JIGSAW);
    assertThat(DiscoveryCartographerPulse.searchedType(DiscoveryPreferences.Structures.DEFAULT, Environment.NETHER))
        .isEqualTo(DiscoveryStructures.FORTRESS);
    assertThat(DiscoveryCartographerPulse.searchedType(DiscoveryPreferences.Structures.DEFAULT, Environment.THE_END))
        .isEqualTo(DiscoveryStructures.END_CITY);
  }

  @Test
  void aChosenStructureKindIsSearchedInEveryDimension() {
    assertThat(DiscoveryCartographerPulse.searchedType(DiscoveryPreferences.Structures.STRONGHOLD, Environment.NETHER))
        .isEqualTo(DiscoveryStructures.STRONGHOLD);
  }

  @Test
  void theDirectionLineRunsLevelBelowTheEyesSoAPlayerFacingTheFindSeesItAsALine() {
    Loc eye = new Loc(WORLD, 0.0D, 65.62D, 0.0D);
    Loc village = new Loc(WORLD, 125.0D, 65.62D, 0.0D);

    DiscoveryCartographerPulse.Line line = DiscoveryCartographerPulse.directionLine(eye, village);

    assertThat(line).isNotNull();
    assertThat(line.start().y()).isEqualTo(line.end().y()).isLessThan(eye.y() - 0.5D);
    assertThat(line.start().x()).isGreaterThan(eye.x());
    assertThat(line.end().x() - line.start().x()).isCloseTo(8.0D, within(1.0E-9D));
    assertThat(line.end().z()).isCloseTo(0.0D, within(1.0E-9D));
    assertThat(line.horizontal()).isCloseTo(125.0D, within(1.0E-9D));
  }

  @Test
  void theDirectionLineFollowsTheBearingWhateverTheHeightOfTheFind() {
    Loc eye = new Loc(WORLD, 10.0D, 70.0D, 10.0D);
    Loc deep = new Loc(WORLD, 10.0D, -20.0D, -290.0D);

    DiscoveryCartographerPulse.Line line = DiscoveryCartographerPulse.directionLine(eye, deep);

    assertThat(line).isNotNull();
    assertThat(line.start().y()).isEqualTo(line.end().y());
    assertThat(line.end().z()).isLessThan(line.start().z());
    assertThat(line.bearing().z()).isCloseTo(-1.0D, within(1.0E-9D));
  }

  @Test
  void aFindStraightOverheadDrawsNoLineAndANearOneStopsAtIt() {
    Loc eye = new Loc(WORLD, 0.0D, 65.0D, 0.0D);

    assertThat(DiscoveryCartographerPulse.directionLine(eye, new Loc(WORLD, 0.0D, 90.0D, 0.0D))).isNull();
    DiscoveryCartographerPulse.Line near = DiscoveryCartographerPulse.directionLine(eye, new Loc(WORLD, 0.0D, 65.0D, 4.0D));
    assertThat(near).isNotNull();
    assertThat(near.end().z()).isCloseTo(4.0D, within(1.0E-9D));
  }
}
