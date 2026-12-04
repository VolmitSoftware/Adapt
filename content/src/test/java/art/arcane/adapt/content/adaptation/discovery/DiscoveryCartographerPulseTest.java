package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoveryCartographerPulseTest {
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
}
