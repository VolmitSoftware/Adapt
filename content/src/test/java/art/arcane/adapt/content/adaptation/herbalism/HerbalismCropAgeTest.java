package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** An age property counts as crop growth only where it measures ripeness. */
class HerbalismCropAgeTest {
  @Test
  void blocksWhoseAgeIsNotRipenessAreNeverMature() {
    for (String type : new String[]{"twisting_vines", "weeping_vines", "cave_vines", "kelp", "chorus_flower", "fire",
        "frosted_ice", "brittle_ice", "bamboo", "sugar_cane", "cactus"}) {
      assertThat(HerbalismHarvest.isMature(block(type, 7))).as(type).isFalse();
    }
  }

  @Test
  void ripeCropsAreMature() {
    assertThat(HerbalismHarvest.isMature(block("wheat", 7))).isTrue();
    assertThat(HerbalismHarvest.isMature(block("wheat", 3))).isFalse();
    assertThat(HerbalismHarvest.isMature(block("sweet_berry_bush", 7))).isTrue();
  }

  @Test
  void sporeBloomPaysOnlyForSoilThatWasNotAlreadyFungalGround() {
    assertThat(HerbalismSporeBloom.paysForSoil(Id.minecraft("mycelium"))).isFalse();
    assertThat(HerbalismSporeBloom.paysForSoil(Id.minecraft("podzol"))).isFalse();
    assertThat(HerbalismSporeBloom.paysForSoil(Id.minecraft("dirt"))).isTrue();
    assertThat(HerbalismSporeBloom.paysForSoil(Id.minecraft("grass_block"))).isTrue();
  }

  private static BlockRef block(String type, int age) {
    BlockRef block = mock(BlockRef.class);
    BlockStateRef state = FakeBlockState.of(type).with("age", Integer.toString(age));
    when(block.type()).thenReturn(Id.minecraft(type));
    when(block.state()).thenReturn(state);
    return block;
  }
}
