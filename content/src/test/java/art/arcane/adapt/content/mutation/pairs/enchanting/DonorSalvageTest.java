package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.ArcaneHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.menu.ClickKind;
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

/** Enchanting leading Crafting, third ability: Donor Salvage breaks a stripped donor into its main ingredient. */
class DonorSalvageTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id IRON = Id.minecraft("iron_ingot");

  @Test
  void aDonorStrippedBareWhileSneakingBreaksDownAtTheTopLevel() {
    bench.ability("enchanting", "crafting", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("enchanting", "crafting", AbilitySlot.THIRD, DonorSalvage.class)).isNotNull();

    InventoryClickEvent move = move(true);

    assertThat(move.cursor().isEmpty()).isTrue();
    assertThat(bench.count(IRON)).isGreaterThan(0);
  }

  @Test
  void theFirstLevelReturnsNoMoreThanTheTop() {
    bench.ability("enchanting", "crafting", AbilitySlot.THIRD, 1);

    move(true);

    assertThat(bench.count(IRON)).isBetween(0, 1);
  }

  @Test
  void standingUpKeepsTheBareDonor() {
    bench.ability("enchanting", "crafting", AbilitySlot.THIRD, 3);

    InventoryClickEvent move = move(false);

    assertThat(move.cursor().type()).isEqualTo(Id.minecraft("iron_sword"));
    assertThat(bench.count(IRON)).isZero();
  }

  private InventoryClickEvent move(boolean sneaking) {
    bench.upgrade("enchanting", ArcaneHand.class, 3);
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("iron_sword"), RecipeView.Kind.SHAPED, List.of("I", "I", "S"),
        Map.of('I', RecipeChoice.ofTypes(List.of(IRON)), 'S', RecipeChoice.ofTypes(List.of(Id.minecraft("stick")))), List.of(),
        FakeItem.tool("iron_sword", 250)));
    bench.player.setLevel(30);
    bench.player.setSneaking(sneaking);
    return bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 10, 10,
        SlotKind.CONTAINER, ClickKind.RIGHT, InventoryAction.SWAP_WITH_CURSOR, -1, FakeItem.tool("iron_pickaxe", 250),
        FakeItem.tool("iron_sword", 250).enchant("unbreaking", 1)));
  }
}
