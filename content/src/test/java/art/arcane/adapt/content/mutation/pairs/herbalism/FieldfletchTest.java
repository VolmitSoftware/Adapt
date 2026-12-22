package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.ArtisansLedger;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, first ability: Fieldfletch tips arrows with crops at the table and through the Ledger. */
class FieldfletchTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id POTATO = Id.minecraft("poisonous_potato");
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void levelOneMakesEightPoisonArrowsThatPoisonForSixSeconds() {
    learn(1);

    ItemRef arrows = prepare("poisonous_potato").result();

    assertThat(arrows.type()).isEqualTo(Fieldfletch.TIPPED);
    assertThat(arrows.amount()).isEqualTo(8);
    EffectInstance effect = effect(arrows);
    assertThat(effect.type()).isEqualTo(POISON);
    assertThat(effect.durationTicks() / 8).isEqualTo(6 * 20);
    assertThat(effect.amplifier()).isZero();
  }

  @Test
  void theCraftersLevelSetsTheLengthAndLevelThreeGivesPoisonTwo() {
    learn(3);

    EffectInstance effect = effect(prepare("poisonous_potato").result());

    assertThat(effect.durationTicks() / 8).isEqualTo(10 * 20);
    assertThat(effect.amplifier()).isEqualTo(1);
  }

  @Test
  void eachCropTipsItsOwnEffectWithinTheCaps() {
    learn(3);

    assertThat(effect(prepare("sweet_berries").result()).type()).isEqualTo(SLOWNESS);
    assertThat(effect(prepare("sweet_berries").result()).amplifier()).isEqualTo(1);
    assertThat(effect(prepare("glow_berries").result()).durationTicks() / 8).isEqualTo(60 * 20);
    assertThat(effect(prepare("nether_wart").result()).type()).isEqualTo(Id.minecraft("weakness"));
    EffectInstance levitation = effect(prepare("chorus_fruit").result());
    assertThat(levitation.type()).isEqualTo(Id.minecraft("levitation"));
    assertThat(levitation.durationTicks() / 8).isEqualTo(4 * 20);
  }

  @Test
  void everyRecipeIsEightArrowsAroundOneCropForEightTippedArrows() {
    learn(1);

    for (String crop : Fieldfletch.CROPS) {
      RecipeSpec.Shaped recipe = (RecipeSpec.Shaped) bench.platform.recipes().spec(Fieldfletch.recipe(crop));
      assertThat(recipe.shape()).containsExactly("AAA", "ACA", "AAA");
      assertThat(recipe.ingredients().get('A')).isEqualTo(Ingredient.of(ARROW));
      assertThat(recipe.ingredients().get('C')).isEqualTo(Ingredient.of(Id.minecraft(crop)));
      assertThat(prepare(crop).result().amount()).isEqualTo(8);
    }
  }

  @Test
  void withoutTheAbilityTheGridShowsNothing() {
    bench.kit.mutate("herbalism", "crafting");

    assertThat(prepare("sweet_berries").result().isEmpty()).isTrue();
  }

  @Test
  void theRecipesEnterTheBookOnLearnAndLeaveItOnUnlearn() {
    List<Id> keys = new ArrayList<>();
    for (String crop : Fieldfletch.CROPS) {
      keys.add(Fieldfletch.recipe(crop));
    }
    bench.kit.mutate("herbalism", "crafting");
    sync();
    assertThat(bench.platform.recipes().discovered(bench.player)).doesNotContainAnyElementsOf(keys);

    bench.kit.learn("herbalism", "crafting", AbilitySlot.FIRST, 1);
    sync();
    assertThat(bench.platform.recipes().discovered(bench.player)).containsAll(keys);

    bench.kit.learn("herbalism", "crafting", AbilitySlot.FIRST, 0);
    sync();
    assertThat(bench.platform.recipes().discovered(bench.player)).doesNotContainAnyElementsOf(keys);
  }

  @Test
  void fieldWorkshopCraftsAWholeStackFromTheLedgerAtTheCraftersLevel() {
    learn(2);
    bench.upgrade("crafting", FieldWorkshop.class, 1);
    bench.player.inventory().setItem(8, ArtisansLedger.ITEM.create(new ArtisansLedger.Data()));
    bench.player.inventory().setItem(1, new FakeItem(ARROW, 64));
    bench.player.inventory().setItem(2, new FakeItem(POTATO, 8));

    PlayerInteractEvent click = sneakUse(new FakeItem(BERRIES, 8));

    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.count(Fieldfletch.TIPPED)).isEqualTo(64);
    assertThat(bench.count(ARROW)).isZero();
    assertThat(bench.count(BERRIES)).isZero();
    assertThat(bench.count(POTATO)).isEqualTo(8);
    ItemRef made = bench.player.inventory().item(bench.player.inventory().first(Fieldfletch.TIPPED));
    assertThat(effect(made).type()).isEqualTo(SLOWNESS);
    assertThat(effect(made).durationTicks() / 8).isEqualTo(8 * 20);
  }

  @Test
  void theLedgerPathNeedsFieldWorkshop() {
    learn(1);
    bench.player.inventory().setItem(8, ArtisansLedger.ITEM.create(new ArtisansLedger.Data()));
    bench.player.inventory().setItem(1, new FakeItem(ARROW, 64));

    PlayerInteractEvent click = sneakUse(new FakeItem(BERRIES, 8));

    assertThat(click.useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(bench.count(Fieldfletch.TIPPED)).isZero();
    assertThat(bench.count(ARROW)).isEqualTo(64);
  }

  @Test
  void theCuePlaysOnceTheCraftingTableIsClosed() {
    learn(1);
    bench.player.openMenu(new FakeInventory(), bench.player.location());
    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      ItemRef arrows = prepare("glow_berries").result();
      bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
          InventoryAction.PICKUP_ALL, -1, arrows, FakeItem.empty(), Fieldfletch.recipe("glow_berries"),
          CraftItemEvent.RecipeKind.SHAPED, grid("glow_berries")));
      assertThat(spy.sent("fieldfletch")).isFalse();

      bench.player.openMenu(null, null);
      bench.adapt.post(new InventoryCloseEvent(bench.player, InventoryKind.WORKBENCH));

      assertThat(spy.named("fieldfletch")).singleElement()
          .satisfies((HerbalismCueSpy.Sent sent) -> assertThat(sent.args().id("effect", null))
              .isEqualTo(Id.minecraft("glowing")));
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "crafting", AbilitySlot.FIRST, level);
  }

  private void sync() {
    bench.adapt.core().getAdaptServer().synchronizeRecipeBook(bench.player.uuid(), bench.profile);
    bench.advance(2);
  }

  private PrepareItemCraftEvent prepare(String crop) {
    ItemRef shown = bench.platform.recipes().spec(Fieldfletch.recipe(crop)).result().copy();
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, grid(crop), Fieldfletch.recipe(crop),
        CraftItemEvent.RecipeKind.SHAPED, false, shown));
  }

  private PlayerInteractEvent sneakUse(ItemRef held) {
    bench.player.holding(held);
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        held, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private static List<ItemRef> grid(String crop) {
    List<ItemRef> cells = new ArrayList<>();
    for (int cell = 0; cell < 9; cell++) {
      cells.add(cell == 4 ? FakeItem.of(crop) : new FakeItem(ARROW, 1));
    }
    return cells;
  }

  private static EffectInstance effect(ItemRef arrows) {
    PotionContents contents = arrows.potionContents().orElseThrow();
    assertThat(contents.customEffects()).hasSize(1);
    return contents.customEffects().getFirst();
  }
}
