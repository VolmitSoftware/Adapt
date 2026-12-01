package art.arcane.adapt.bukkit.platform.world;

import art.arcane.adapt.platform.value.Id;
import org.bukkit.TreeType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BukkitTreesTest {
  @Test
  void plantedHugeFungiGrowAsTheirBukkitTreeTypes() {
    assertThat(BukkitTrees.treeType(Id.minecraft("crimson_fungus_planted"))).isEqualTo(TreeType.CRIMSON_FUNGUS);
    assertThat(BukkitTrees.treeType(Id.minecraft("warped_fungus_planted"))).isEqualTo(TreeType.WARPED_FUNGUS);
  }
}
