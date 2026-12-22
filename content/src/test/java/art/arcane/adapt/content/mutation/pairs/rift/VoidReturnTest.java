package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Crafting, third ability: Void Return salvages broken gear into the ender chest. */
class VoidReturnTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillCrafting.class));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(CHESTPLATE, RecipeView.Kind.SHAPED,
        List.of("I I", "III", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(IRON))), List.of(),
        FakeItem.tool(CHESTPLATE, 240)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBrokenChestplateReturnsFortyPercentOfItsIronAtTheFirstLevel() {
    bench.ability("rift", "crafting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "crafting", AbilitySlot.THIRD, VoidReturn.class)).isNotNull();

    breakChestplate();

    assertThat(bench.player.enderChest().contains(IRON, 3)).isTrue();
    assertThat(bench.player.enderChest().contains(IRON, 4)).isFalse();
  }

  @Test
  void theTopLevelReturnsEightyPercent() {
    bench.ability("rift", "crafting", AbilitySlot.THIRD, 3);

    breakChestplate();

    assertThat(bench.player.enderChest().contains(IRON, 6)).isTrue();
    assertThat(bench.player.enderChest().contains(IRON, 7)).isFalse();
  }

  @Test
  void gearWithoutARecipeReturnsNothing() {
    bench.ability("rift", "crafting", AbilitySlot.THIRD, 3);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool("trident", 250)));

    assertThat(bench.player.enderChest().contents().stream().allMatch((ItemRef item) -> item == null || item.isEmpty()))
        .isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothingBack() {
    bench.kit.mutate("rift", "crafting");

    breakChestplate();

    assertThat(bench.player.enderChest().contains(IRON, 1)).isFalse();
  }

  private void breakChestplate() {
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool(CHESTPLATE, 240)));
  }
}
