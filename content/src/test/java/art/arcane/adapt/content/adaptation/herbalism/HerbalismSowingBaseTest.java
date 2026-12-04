package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismSowingBaseTest {
  private static final Id WHEAT_SEEDS = Id.minecraft("wheat_seeds");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id GRASS = Id.minecraft("grass_block");

  @Test
  void farmlandIsTheOnlySeedBaseWithoutTilling() {
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, HerbalismSeedSower.FARMLAND, false)).isTrue();
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, DIRT, false)).isFalse();
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, GRASS, false)).isFalse();
  }

  @Test
  void tillingAcceptsBareDirtAndGrass() {
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, DIRT, true)).isTrue();
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, GRASS, true)).isTrue();
    assertThat(HerbalismSowing.isValidBase(WHEAT_SEEDS, Id.minecraft("stone"), true)).isFalse();
  }

  @Test
  void netherWartStillNeedsSoulSandWhenTilling() {
    assertThat(HerbalismSowing.isValidBase(HerbalismSeedSower.NETHER_WART, DIRT, true)).isFalse();
    assertThat(HerbalismSowing.isValidBase(HerbalismSeedSower.NETHER_WART, HerbalismSeedSower.SOUL_SAND, true)).isTrue();
  }
}
