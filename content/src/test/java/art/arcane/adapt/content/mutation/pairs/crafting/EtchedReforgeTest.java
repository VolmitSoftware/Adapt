package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeContainer;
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

  @Test
  void noEtchedResultIsShownWhileTheCooldownRuns() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 1, EtchedReforge.class);
    PairCooldowns.set(reforge, 60_000L);
    FakeContainer table = new FakeContainer(4);
    craft.bench.player.openMenu(table, new Loc(craft.bench.world, 2D, SignatureBench.Y, 0D));
    assertThat(prepare(table).result().isEmpty()).isFalse();
    craft.bench.adapt.post(new InventoryClickEvent(craft.bench.player, InventoryKind.SMITHING, InventoryKind.SMITHING, 3, 3,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, table.item(3), FakeItem.empty()));
    assertThat(table.item(1).isEmpty()).isTrue();

    assertThat(prepare(table).result().isEmpty()).isTrue();
  }

  @Test
  void theLevelThreeRaiseFiresOncePerPiece() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);
    ItemRef once = reforge.etched(book(), Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), FakeItem.of("iron_ingot"), 3);

    ItemRef twice = reforge.etched(book(), once, FakeItem.of("iron_ingot"), 3);

    assertThat(once.enchantmentLevel(FORTUNE)).isEqualTo(2);
    assertThat(twice.enchantmentLevel(FORTUNE)).isEqualTo(2);
    assertThat(twice.enchantmentLevel(UNBREAKING)).isEqualTo(2);
    assertThat(twice.enchantmentLevel(EFFICIENCY)).isEqualTo(4);
  }

  @Test
  void aRaisedEnchantmentReadsOneLowerToUnpickingAndGrindstones() {
    EtchedReforge reforge = craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);
    ItemRef raised = reforge.etched(book(), Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), FakeItem.of("iron_ingot"), 3);

    assertThat(EtchedReforge.unraised(raised, FORTUNE, raised.enchantmentLevel(FORTUNE))).isEqualTo(1);
    assertThat(EtchedReforge.unraised(raised, UNBREAKING, raised.enchantmentLevel(UNBREAKING))).isEqualTo(2);
    assertThat(EtchedReforge.unraised(FakeItem.tool("iron_pickaxe", 250), FORTUNE, 3)).isEqualTo(3);
  }

  @Test
  void aTableReforgeTeachesTheLibraryTheBooksOwnLevelAndPlaysItsCue() {
    craft.ability(AbilitySlot.FIRST, 3, EtchedReforge.class);
    craft.bench.kit.learn("crafting", "enchanting", AbilitySlot.THIRD, 1);
    ScribedLibrary library = craft.bench.handler("crafting", "enchanting", AbilitySlot.THIRD, ScribedLibrary.class);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.ETCHED_REFORGE);
    FakeContainer table = new FakeContainer(4);
    craft.bench.player.openMenu(table, new Loc(craft.bench.world, 2D, SignatureBench.Y, 0D));
    ItemRef efficiency = FakeItem.of("enchanted_book");
    efficiency.setStoredEnchantment(EFFICIENCY, 4);
    table.setItem(0, efficiency);
    table.setItem(1, Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30));
    table.setItem(2, FakeItem.of("iron_ingot"));
    PrepareResultEvent prepared = craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(table.item(0), table.item(1), table.item(2)), FakeItem.of("enchanted_book")));
    table.setItem(3, prepared.result());

    craft.bench.adapt.post(new InventoryClickEvent(craft.bench.player, InventoryKind.SMITHING, InventoryKind.SMITHING, 3, 3,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, table.item(3), FakeItem.empty()));

    assertThat(library.library(craft.bench.player)).containsExactly(java.util.Map.entry(EFFICIENCY, 4));
    assertThat(cues).hasSize(1);
    assertThat(prepared.result().enchantmentLevel(EFFICIENCY)).isEqualTo(5);
  }

  private PrepareResultEvent prepare(FakeContainer table) {
    table.setItem(0, book());
    table.setItem(1, FakeItem.tool("iron_pickaxe", 250));
    table.setItem(2, FakeItem.of("iron_ingot"));
    PrepareResultEvent prepared = craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(table.item(0), table.item(1), table.item(2)), FakeItem.of("enchanted_book")));
    table.setItem(3, prepared.result());
    return prepared;
  }

  private static ItemRef book() {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(EFFICIENCY, 4);
    book.setStoredEnchantment(UNBREAKING, 2);
    book.setStoredEnchantment(FORTUNE, 1);
    return book;
  }
}
