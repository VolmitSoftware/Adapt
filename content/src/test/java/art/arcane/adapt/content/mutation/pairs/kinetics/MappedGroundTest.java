package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MappedGroundTest {
  @Test
  void biomesTakeTheMapColourOfTheirGround() {
    assertThat(MappedGround.mapColor(Id.minecraft("desert"))).isEqualTo(new Rgb(247, 233, 163));
    assertThat(MappedGround.mapColor(Id.minecraft("frozen_ocean"))).isEqualTo(new Rgb(160, 160, 255));
    assertThat(MappedGround.mapColor(Id.minecraft("snowy_beach"))).isEqualTo(new Rgb(255, 255, 255));
    assertThat(MappedGround.mapColor(Id.minecraft("deep_ocean"))).isEqualTo(new Rgb(64, 64, 255));
    assertThat(MappedGround.mapColor(Id.minecraft("old_growth_birch_forest"))).isEqualTo(new Rgb(0, 124, 0));
    assertThat(MappedGround.mapColor(Id.minecraft("plains"))).isEqualTo(new Rgb(127, 178, 56));
    assertThat(MappedGround.mapColor(null)).isEqualTo(new Rgb(127, 178, 56));
  }
}
