package art.arcane.adapt.content.skill;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgilityRoadChargeTest {
  @Test
  void roadBarFillsByTheShareRunAndCountsBlocks() {
    List<String> lines = AgilityDeclarations.roadBar(new AgilityDeclarations.RoadCharge(45D, 150D));

    assertThat(lines).hasSize(1);
    assertThat(lines.get(0)).contains("<aqua>\u25AE\u25AE\u25AE</aqua>").contains("45/150");
    assertThat(AgilityDeclarations.roadBar(new AgilityDeclarations.RoadCharge(400D, 150D)).get(0))
        .contains("<aqua>" + "\u25AE".repeat(10) + "</aqua>");
  }

  @Test
  void roadChargeSurvivesItsCodec() {
    AgilityDeclarations.RoadCharge charge = new AgilityDeclarations.RoadCharge(12.3D, 150D);

    assertThat(AgilityDeclarations.ROAD_CHARGE_CODEC.decode(AgilityDeclarations.ROAD_CHARGE_CODEC.encode(charge)))
        .isEqualTo(charge);
  }
}
