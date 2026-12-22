package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Where Ranged's pair effects sit and which vanilla sounds they borrow. */
class RangedPairLooksTest {
  @Test
  void tripShotSmokeSitsOnTheTrapsOwnTopFace() {
    assertThat(TripShot.trapTop(Id.minecraft("tripwire"))).isEqualTo(0.1D);
    assertThat(TripShot.trapTop(Id.minecraft("stone_pressure_plate"))).isEqualTo(0.07D);
    assertThat(TripShot.trapTop(Id.minecraft("light_weighted_pressure_plate"))).isEqualTo(0.07D);
    assertThat(TripShot.trapTop(Id.minecraft("tripwire_hook"))).isEqualTo(0.5D);
  }

  @Test
  void everyGolemBodyLocksOnWithItsOwnMaterialSound() {
    assertThat(SpotterShot.lock(GolemBody.IRON).sound()).isEqualTo(Id.minecraft("block.chain.place"));
    assertThat(SpotterShot.lock(GolemBody.COPPER).sound()).isEqualTo(Id.minecraft("block.copper.hit"));
    assertThat(SpotterShot.lock(GolemBody.FROST).sound()).isEqualTo(Id.minecraft("block.powder_snow.step"));
    assertThat(SpotterShot.lock(GolemBody.BONE).sound()).isEqualTo(Id.minecraft("block.bone_block.hit"));
  }

  @Test
  void aBrushedFindBreaksWithItsOwnBlocksSound() {
    assertThat(BrushShot.brushDone(Id.minecraft("suspicious_gravel"))).isEqualTo(Id.minecraft("block.suspicious_gravel.break"));
    assertThat(BrushShot.brushDone(Id.minecraft("suspicious_sand"))).isEqualTo(Id.minecraft("block.suspicious_sand.break"));
  }
}
