package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Enchanting, first ability: Etched Reforge writes a book onto gear at the smithing table. */
class EtchedReforgeTest {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id FORTUNE = Id.minecraft("fortune");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theFirstLevelWritesTheBooksHighestEnchantment() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 1, EtchedReforge.class);

    ItemRef etched = reforge.etched(book(), FakeItem.tool("iron_pickaxe", 250), FakeItem.of("iron_ingot"), 1);

    assertThat(etched.enchantments()).containsOnlyKeys(EFFICIENCY);
  }

  @Test
  void theTopLevelWritesThreeAndRaisesTheLowestOnMasterworkGear() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);

    ItemRef etched = reforge.etched(book(), Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), FakeItem.of("iron_ingot"), 3);

    assertThat(etched.enchantments()).containsOnlyKeys(EFFICIENCY, UNBREAKING, FORTUNE);
    assertThat(etched.enchantmentLevel(FORTUNE)).isEqualTo(2);
  }

  @Test
  void theWrongMaterialIsNoReforge() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);

    assertThat(reforge.etched(book(), FakeItem.tool("iron_pickaxe", 250), FakeItem.of("diamond"), 3)).isNull();
  }

  @Test
  void theSmithingTableTakesAnEnchantedBookAsTheTemplate() {
    craft.ability(AbilitySlot.FIRST, 1, EtchedReforge.class);

    RecipeSpec.Smithing recipe = (RecipeSpec.Smithing) craft.bench.platform.recipes().spec(EtchedReforge.RECIPE);

    assertThat(((Ingredient.Matching) recipe.template()).matches().test(book())).isTrue();
    assertThat(((Ingredient.AnyOf) recipe.base()).types()).contains(Id.minecraft("iron_pickaxe"), Id.minecraft("wooden_sword"));
    assertThat(((Ingredient.AnyOf) recipe.addition()).types()).contains(Id.minecraft("iron_ingot"));
  }

  @Test
  void withoutTheAbilityABookReforgeMakesNothing() {
    craft.mutateOnly();

    PrepareResultEvent prepared = craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(book(), FakeItem.tool("iron_pickaxe", 250), FakeItem.of("iron_ingot")), FakeItem.of("enchanted_book")));

    assertThat(prepared.result().isEmpty()).isTrue();
  }

  private static ItemRef book() {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(EFFICIENCY, 4);
    book.setStoredEnchantment(UNBREAKING, 2);
    book.setStoredEnchantment(FORTUNE, 1);
    return book;
  }
}
