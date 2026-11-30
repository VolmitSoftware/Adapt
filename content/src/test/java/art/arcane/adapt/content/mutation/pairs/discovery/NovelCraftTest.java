package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Crafting, first ability: Novel Craft rewards the first craft of an item. */
class NovelCraftTest {
  private static final List<ItemRef> MATRIX = List.of(new FakeItem(Id.minecraft("oak_planks"), 1),
      new FakeItem(Id.minecraft("stick"), 1), new FakeItem(Id.minecraft("stick"), 1));

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFirstCraftPaysForEachMaterialOnce() {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, 1);

    DiscoveryBench.craft(bench, FakeItem.tool("wooden_shovel", 59), MATRIX);
    DiscoveryBench.craft(bench, FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.player.totalExperience()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("wooden_shovel"))).isZero();
  }

  @Test
  void theSecondLevelGivesASecondResult() {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, 2);

    DiscoveryBench.craft(bench, FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.count(Id.minecraft("wooden_shovel"))).isEqualTo(1);
    assertThat(bench.player.totalExperience()).isEqualTo(6);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    bench.kit.mutate("discovery", "crafting");

    DiscoveryBench.craft(bench, FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.player.totalExperience()).isZero();
  }
}
