package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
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

    craft(FakeItem.tool("wooden_shovel", 59), MATRIX);
    craft(FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.player.totalExperience()).isEqualTo(4);
    assertThat(bench.count(Id.minecraft("wooden_shovel"))).isZero();
  }

  @Test
  void theSecondLevelGivesASecondResult() {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, 2);

    craft(FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.count(Id.minecraft("wooden_shovel"))).isEqualTo(1);
    assertThat(bench.player.totalExperience()).isEqualTo(6);
  }

  @Test
  void aResultNeverTakenCannotAwardOrUseUpTheFirstCraft() {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, 2);
    ItemRef shovel = FakeItem.tool("wooden_shovel", 59);
    DiscoveryBench.craft(bench, shovel, MATRIX);
    bench.advance(2);

    assertThat(bench.count(shovel.type())).isZero();
    assertThat(bench.player.totalExperience()).isZero();
    craft(shovel, MATRIX);
    assertThat(bench.count(shovel.type())).isOne();
  }

  @Test
  void dyeingStorageNeverDuplicatesItsContents() {
    bench.ability("discovery", "crafting", AbilitySlot.FIRST, 2);
    ItemRef shulker = FakeItem.of("purple_shulker_box");
    shulker.setContainerContents(List.of(FakeItem.of("diamond_block")));
    craft(shulker, List.of(FakeItem.of("shulker_box"), FakeItem.of("purple_dye")));
    ItemRef bundle = FakeItem.of("bundle");
    bundle.setBundleContents(List.of(FakeItem.of("emerald_block")));
    craft(bundle, List.of(FakeItem.of("red_bundle"), FakeItem.of("purple_dye")));

    assertThat(bench.count(shulker.type())).isOne();
    assertThat(bench.count(bundle.type())).isOne();
    for (ItemRef extra : bench.player.inventory().contents()) {
      if (extra != null && !extra.isEmpty()) {
        assertThat(extra.containerContents().orElse(List.of())).allMatch(ItemRef::isEmpty);
        assertThat(extra.bundleContents().orElse(List.of())).isEmpty();
      }
    }
    assertThat(shulker.containerContents().orElseThrow().getFirst().type()).isEqualTo(Id.minecraft("diamond_block"));
    assertThat(bundle.bundleContents().orElseThrow()).hasSize(1);
  }

  private void craft(ItemRef result, List<ItemRef> matrix) {
    var click = DiscoveryBench.craft(bench, result, matrix);
    bench.adapt.post(new ItemCraftedEvent(bench.player, result.copy(), click.recipeKey()));
    bench.advance(2);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    bench.kit.mutate("discovery", "crafting");

    craft(FakeItem.tool("wooden_shovel", 59), MATRIX);

    assertThat(bench.player.totalExperience()).isZero();
  }
}
