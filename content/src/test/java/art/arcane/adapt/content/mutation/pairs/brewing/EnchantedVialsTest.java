package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Enchanting, first ability: Enchanted Vials adds a book's matching effect to a brew. */
class EnchantedVialsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private BlockRef stand() {
    return bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
  }

  private void complete(BlockRef stand, BrewingRecipe recipe, ItemRef ingredient) {
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1, ingredient));
  }

  @Test
  void aSharpnessBookAddsAQuarterLengthOfStrengthToSwiftness() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 1);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);

    ItemRef potion = brewWith(ability, "sharpness");

    assertThat(Brews.effects(potion)).contains(EffectInstance.of(BrewTestKit.STRENGTH, 900, 0));
  }

  @Test
  void theTopLevelGivesThreeQuarters() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 3);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);

    ItemRef potion = brewWith(ability, "protection");

    assertThat(Brews.effects(potion)).contains(EffectInstance.of(BrewTestKit.RESISTANCE, 2700, 0));
  }

  @Test
  void aBookWithNoMatchingEnchantmentAddsNothing() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 3);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);

    ItemRef potion = brewWith(ability, "unbreaking");

    assertThat(potion.potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void theStandRefusesABookWithNoMatchingEnchantment() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 3);
    bench.player.openContainer(stand());

    InventoryClickEvent click = place(book("mending"));

    assertThat(click.isCancelled()).isTrue();
  }

  @Test
  void theGiftComesFromTheBookInTheStandNotTheLastBookClicked() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 1);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);
    BrewingRecipe recipe = swiftness(ability);
    BlockRef stand = stand();
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.openContainer(stand);
    place(book("sharpness"));
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.PLAYER, 10, 10,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, book("sharpness"), FakeItem.empty()));
    inside.setBottle(0, recipe.result().copy());

    complete(stand, recipe, book("protection"));

    List<EffectInstance> effects = Brews.effects(inside.bottle(0));
    assertThat(effects).contains(EffectInstance.of(BrewTestKit.RESISTANCE, 900, 0));
    assertThat(effects).noneMatch((EffectInstance effect) -> effect.type().equals(BrewTestKit.STRENGTH));
  }

  @Test
  void aClickedBookCannotBeReturnedUnlessItWasConsumed() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 1);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);
    BrewingRecipe recipe = swiftness(ability);
    BlockRef stand = stand();
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.openContainer(stand);
    place(book("sharpness")).setCancelled(true);
    inside.setBottle(0, recipe.result().copy());
    bench.player.setHealth(0D);

    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));

    assertThat(inside.ingredient().isEmpty()).isTrue();
  }

  @Test
  void theBookComesBackWhenTheBrewerCannotTakeTheGift() {
    bench.ability("brewing", "enchanting", AbilitySlot.FIRST, 1);
    EnchantedVials ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);
    BrewingRecipe recipe = swiftness(ability);
    BlockRef stand = stand();
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    bench.player.openContainer(stand);
    place(book("sharpness"));
    inside.setBottle(0, recipe.result().copy());
    bench.player.setHealth(0D);

    complete(stand, recipe, book("sharpness"));

    assertThat(inside.ingredient().type()).isEqualTo(Id.minecraft("enchanted_book"));
    assertThat(inside.ingredient().storedEnchantments()).containsKey(Id.minecraft("sharpness"));
  }

  private InventoryClickEvent place(ItemRef book) {
    return bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 3, 3,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), book));
  }

  private static ItemRef book(String enchantment) {
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), 3);
    return book;
  }

  private static BrewingRecipe swiftness(EnchantedVials ability) {
    return ability.getBrewingRecipes().stream()
        .filter((BrewingRecipe r) -> r.id().path().endsWith("swiftness")).findFirst().orElseThrow();
  }

  private ItemRef brewWith(EnchantedVials ability, String enchantment) {
    BrewingRecipe recipe = ability.getBrewingRecipes().stream()
        .filter((BrewingRecipe r) -> r.id().path().endsWith("swiftness")).findFirst().orElseThrow();
    BlockRef stand = stand();
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    ItemRef book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), 3);
    bench.player.openContainer(stand);
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 3, 3,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), book));
    inside.setBottle(0, recipe.result().copy());
    complete(stand, recipe, book);
    return inside.bottle(0);
  }
}
