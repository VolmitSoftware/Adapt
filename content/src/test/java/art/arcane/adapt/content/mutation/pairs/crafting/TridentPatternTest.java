package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Seaborne, first ability: Trident Pattern adds a trident recipe that rolls Masterwork. */
class TridentPatternTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillSeaborne.class, "seaborne");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theTridentRecipeIsRegistered() {
    craft.ability(AbilitySlot.FIRST, 1, TridentPattern.class);

    assertThat(craft.bench.platform.recipes().registered()).contains(TridentPattern.RECIPE);
  }

  @Test
  void craftedTridentsRollMasterwork() {
    craft.ability(AbilitySlot.FIRST, 3, TridentPattern.class);
    craft.learn("crafting", "crafting/masterwork", 5, CraftingMasterwork.class);

    assertThat(rolled()).isPositive();
  }

  @Test
  void withoutMasterworkNoTridentRolls() {
    craft.ability(AbilitySlot.FIRST, 3, TridentPattern.class);

    assertThat(rolled()).isZero();
  }

  private int rolled() {
    int rolled = 0;
    for (int craftNumber = 0; craftNumber < 40; craftNumber++) {
      ItemRef trident = craft.craft(FakeItem.tool("trident", 250), TridentPattern.RECIPE).currentItem();
      rolled += Forging.isMasterwork(trident) ? 1 : 0;
    }
    return rolled;
  }
}
