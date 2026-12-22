package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.api.event.AdaptEffectEvent;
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

/** Brewing leading Enchanting, first ability: Enchanted Vials adds a book's matching effect for the potion's length. */
class EnchantedVialsTest {
  private static final Id HASTE = Id.minecraft("haste");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private EnchantedVials ability;
  private FakeBrewingStand inside;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
    bench.platform.host().potion(Id.minecraft("long_swiftness"), EffectInstance.of(BrewTestKit.SPEED, 9600, 0));
    bench.platform.host().potion(Id.minecraft("strong_strength"), EffectInstance.of(BrewTestKit.STRENGTH, 1800, 1));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "enchanting", AbilitySlot.FIRST, level);
    } else {
      bench.ability("brewing", "enchanting", AbilitySlot.FIRST, level);
      mutated = true;
    }
    ability = bench.handler("brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials.class);
  }

  private BlockRef stand() {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    inside = bench.world.brewingStand(stand.pos());
    return stand;
  }

  private BrewingRecipe recipe(String bottle, String base) {
    Id id = Id.adapt("brewing-vial-" + bottle + "-" + base.replace('_', '-'));
    return ability.getBrewingRecipes().stream().filter((BrewingRecipe r) -> r.id().equals(id)).findFirst().orElseThrow();
  }

  private InventoryClickEvent place(ItemRef book) {
    return bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 3, 3,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), book));
  }

  private static ItemRef book(int level, String... enchantments) {
    ItemRef book = FakeItem.of("enchanted_book");
    for (String enchantment : enchantments) {
      book.setStoredEnchantment(Id.minecraft(enchantment), level);
    }
    return book;
  }

  private ItemRef brew(String bottle, String base, ItemRef book) {
    BrewingRecipe recipe = recipe(bottle, base);
    BlockRef stand = stand();
    bench.player.openContainer(stand);
    place(book);
    inside.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1, book));
    return inside.bottle(0);
  }

  private static EffectInstance added(Id type, int ticks, int amplifier) {
    return EffectInstance.of(type, ticks, amplifier).withParticles(true);
  }

  @Test
  void aProtectionBookAddsResistanceForTheWholeLengthOfSwiftness() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.VIAL_GLINT);

    ItemRef potion = brew("regular", "swiftness", book(4, "protection"));

    assertThat(Brews.effects(potion)).contains(added(BrewTestKit.RESISTANCE, 3600, 0));
    assertThat(cues).hasSize(1);
  }

  @Test
  void fullLengthOnAnExtendedBase() {
    learn(1);

    ItemRef potion = brew("regular", "long_swiftness", book(3, "efficiency"));

    assertThat(Brews.effects(potion)).contains(added(HASTE, 9600, 0));
  }

  @Test
  void aStrongSplashBaseTakesTheBookToo() {
    learn(1);

    ItemRef potion = brew("splash", "strong_strength", book(2, "fire_protection"));

    assertThat(potion.type()).isEqualTo(Id.minecraft("splash_potion"));
    assertThat(Brews.effects(potion)).contains(added(BrewTestKit.FIRE_RESISTANCE, 1800, 0));
  }

  @Test
  void aMaxLevelBookAddsLevelTwoOnlyAtTheTopLevel() {
    learn(2);
    assertThat(Brews.effects(brew("regular", "swiftness", book(5, "efficiency")))).contains(added(HASTE, 3600, 0));

    learn(3);
    assertThat(Brews.effects(brew("regular", "swiftness", book(5, "efficiency")))).contains(added(HASTE, 3600, 1));
  }

  @Test
  void resistanceStaysAtLevelOneEvenFromAMaxBook() {
    learn(3);

    ItemRef potion = brew("regular", "swiftness", book(5, "protection"));

    assertThat(Brews.effects(potion)).contains(added(BrewTestKit.RESISTANCE, 3600, 0));
  }

  @Test
  void aSecondEnchantmentAddsASecondEffectOnlyAtTheTopLevel() {
    learn(2);
    List<EffectInstance> two = Brews.effects(brew("regular", "swiftness", book(3, "protection", "efficiency")));
    assertThat(two.stream().filter((EffectInstance e) -> e.type().equals(BrewTestKit.RESISTANCE) || e.type().equals(HASTE)))
        .hasSize(1);

    learn(3);
    List<EffectInstance> three = Brews.effects(brew("regular", "swiftness", book(3, "protection", "efficiency")));
    assertThat(three).contains(added(BrewTestKit.RESISTANCE, 3600, 0), added(HASTE, 3600, 0));
  }

  @Test
  void anEffectThePotionAlreadyHasIsNotAddedAndTheBookComesBack() {
    learn(1);
    ItemRef sharpness = book(3, "sharpness");

    ItemRef potion = brew("regular", "strength", sharpness);

    assertThat(potion.potionContents().orElseThrow().customEffects()).isEmpty();
    assertThat(inside.ingredient().storedEnchantments()).containsKey(Id.minecraft("sharpness"));
  }

  @Test
  void theStandRefusesABookWithNoMatchingEnchantment() {
    learn(3);
    bench.player.openContainer(stand());

    InventoryClickEvent click = place(book(1, "mending"));

    assertThat(click.isCancelled()).isTrue();
  }

  @Test
  void theBookComesBackWhenTheBrewerCannotTakeTheGift() {
    learn(1);
    BrewingRecipe recipe = recipe("regular", "swiftness");
    BlockRef stand = stand();
    bench.player.openContainer(stand);
    ItemRef protection = book(3, "protection");
    place(protection);
    inside.setBottle(0, recipe.result().copy());
    bench.player.setHealth(0D);

    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1, protection));

    assertThat(inside.ingredient().type()).isEqualTo(Id.minecraft("enchanted_book"));
    assertThat(inside.bottle(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }
}
