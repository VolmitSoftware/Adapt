package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OmniToolBlocksTest {
  @Test
  void snowAndSnowBricksAskForTheShovel() {
    for (Id snow : List.of(Id.minecraft("snow_block"), Id.minecraft("snow_bricks"), Id.minecraft("snow_brick_slab"),
        Id.minecraft("snow_brick_stairs"), Id.minecraft("snow_brick_wall"))) {
      assertThat(OmniToolBlocks.prefersShovel(snow)).as("%s", snow).isTrue();
    }
    assertThat(OmniToolBlocks.prefersShovel(Id.minecraft("packed_ice_bricks"))).isFalse();
    assertThat(OmniToolBlocks.prefersShovel(Id.minecraft("polished_calcite"))).isFalse();
  }
}
