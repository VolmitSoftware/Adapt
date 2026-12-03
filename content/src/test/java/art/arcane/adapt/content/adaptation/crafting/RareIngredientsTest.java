package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class RareIngredientsTest {
  private static final Id TEMPLATE = Id.minecraft("netherite_upgrade_smithing_template");
  private static final Id TRIM = Id.minecraft("sentry_armor_trim_smithing_template");
  private static final Id STAR = Id.minecraft("nether_star");
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id NETHERRACK = Id.minecraft("netherrack");

  @Test
  void templatesAndNetherStarsAreRareWhileDiamondsAreNot() {
    assertThat(RareIngredients.rare(TEMPLATE, RareIngredients.DEFAULTS)).isTrue();
    assertThat(RareIngredients.rare(TRIM, RareIngredients.DEFAULTS)).isTrue();
    assertThat(RareIngredients.rare(STAR, RareIngredients.DEFAULTS)).isTrue();
    assertThat(RareIngredients.rare(DIAMOND, RareIngredients.DEFAULTS)).isFalse();
    assertThat(RareIngredients.rare(DIAMOND, List.of("minecraft:diamond"))).isTrue();
  }

  @Test
  void aRareIngredientComesBackOnlyAtItsChanceAndACommonOneTakesItsPlace() {
    Random random = new Random(7L);
    List<Id> grid = List.of(TEMPLATE, DIAMOND, NETHERRACK);
    int templates = 0;
    int commons = 0;
    for (int roll = 0; roll < 3000; roll++) {
      Id pick = RareIngredients.pick(grid, RareIngredients.DEFAULTS, 0.02D, random);
      if (TEMPLATE.equals(pick)) {
        templates++;
      } else if (pick != null) {
        commons++;
      }
    }

    assertThat(templates).isBetween(5, 40);
    assertThat(commons).isEqualTo(3000 - templates);
  }

  @Test
  void aGridOfOnlyRareIngredientsUsuallyRefundsNothing() {
    Random random = new Random(11L);

    assertThat(RareIngredients.pick(List.of(STAR), RareIngredients.DEFAULTS, 0D, random)).isNull();
    assertThat(RareIngredients.pick(List.of(STAR), RareIngredients.DEFAULTS, 1D, random)).isEqualTo(STAR);
  }
}
