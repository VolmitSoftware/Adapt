package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Architect, second ability: Template Copy copies a template's shape onto paper. */
class TemplateCopyTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillArchitect.class, "architect");
    craft.bench.world.set(10, 61, 10, "stone").set(11, 61, 10, "stone");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aTemplateAndFourPaperMakeOneCopyAndTheOriginalComesBack() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("paper", 3));

    CraftItemEvent e = copy();

    assertThat(e.isCancelled()).isFalse();
    assertThat(tool().read(e.currentItem()).orElseThrow().hasPattern()).isTrue();
    assertThat(templates()).isEqualTo(1);
    assertThat(plainPaper()).isZero();
  }

  @Test
  void aPatternedTemplateAndPaperShowACopyInTheResultSlot() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);

    PrepareItemCraftEvent e = craft.prepare(CraftingBench.item("paper"), TemplateCopy.RECIPE, tool().create(source()),
        CraftingBench.item("paper"));

    assertThat(tool().read(e.result()).orElseThrow().hasPattern()).isTrue();
  }

  @Test
  void theTopLevelMakesThreeCopiesForThreePaper() {
    craft.ability(AbilitySlot.SECOND, 3, TemplateCopy.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("paper", 2));

    CraftItemEvent e = copy();

    assertThat(e.isCancelled()).isFalse();
    assertThat(templates()).isEqualTo(3);
  }

  @Test
  void theRecipeMatchesItsPlainPaperRatherThanListingItsType() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);

    RecipeSpec.Shapeless recipe = (RecipeSpec.Shapeless) craft.bench.platform.recipes().spec(TemplateCopy.RECIPE);

    assertThat(recipe.ingredients()).allMatch((Ingredient ingredient) -> ingredient instanceof Ingredient.Matching);
    assertThat(((Ingredient.Matching) recipe.ingredients().get(1)).matches().test(FakeItem.of("paper"))).isTrue();
  }

  @Test
  void tooLittlePaperCancelsTheCopy() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);

    assertThat(copy().isCancelled()).isTrue();
    assertThat(craft.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 3 paper"));
  }

  @Test
  void paperOutsideStorageCannotMakeThePlayerLoseTheRestOfThePrice() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("paper", 2));
    craft.bench.player.inventory().setOffHand(CraftingBench.item("paper"));

    assertThat(copy().isCancelled()).isTrue();
    assertThat(plainPaper()).isEqualTo(3);
    assertThat(templates()).isZero();
  }

  @Test
  void aCancelledCopyDoesNotReturnAnExtraOriginal() {
    craft.ability(AbilitySlot.SECOND, 1, TemplateCopy.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("paper", 3));
    var click = craft.craft(CraftingBench.item("paper"), TemplateCopy.RECIPE, tool().create(source()),
        CraftingBench.item("paper"));
    click.setCancelled(true);
    craft.bench.advance(1);

    assertThat(templates()).isZero();
    assertThat(plainPaper()).isEqualTo(3);
  }

  private CraftItemEvent copy() {
    return craft.complete(craft.craft(CraftingBench.item("paper"), TemplateCopy.RECIPE, tool().create(source()), CraftingBench.item("paper")));
  }

  private MasonsTemplate.Data source() {
    MasonsTemplate.Data source = new MasonsTemplate.Data();
    source.pattern = ArchitectPattern.copy(craft.bench.world, 10, 61, 10, 11, 61, 10);
    source.turns = 2;
    return source;
  }

  private int templates() {
    int count = 0;
    for (ItemRef item : craft.bench.player.inventory().contents()) {
      if (tool().is(item)) {
        count += item.amount();
      }
    }
    return count;
  }

  private int plainPaper() {
    int count = 0;
    for (ItemRef item : craft.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft("paper")) && !tool().is(item)) {
        count += item.amount();
      }
    }
    return count;
  }

  private static MasonsTemplate tool() {
    return MasonsTemplate.find();
  }
}
