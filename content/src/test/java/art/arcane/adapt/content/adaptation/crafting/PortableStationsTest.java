package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PortableStationsTest {
  @Test
  void chippedAndDamagedAnvilsOpenAsAnvils() {
    assertThat(PortableStations.station(Id.minecraft("anvil"))).isEqualTo(CraftingStation.ANVIL);
    assertThat(PortableStations.station(Id.minecraft("chipped_anvil"))).isEqualTo(CraftingStation.ANVIL);
    assertThat(PortableStations.station(Id.minecraft("damaged_anvil"))).isEqualTo(CraftingStation.ANVIL);
  }

  @Test
  void everyStationShowsItsOwnBlockItemInTheHeader() {
    for (CraftingStation station : CraftingStation.values()) {
      assertThat(PortableStations.station(PortableStations.item(station))).isEqualTo(station);
    }
  }
}
