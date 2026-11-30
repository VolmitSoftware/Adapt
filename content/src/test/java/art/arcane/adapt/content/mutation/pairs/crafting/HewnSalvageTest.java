package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Axes, first ability: Hewn Salvage takes drops apart with an axe. */
class HewnSalvageTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anAxeTakesABoatApartForMoreThanHalfItsPlanks() {
    craft.ability(AbilitySlot.FIRST, 1, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(3);
  }

  @Test
  void theTopLevelGivesBackEveryPlank() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
  }

  @Test
  void aRecipeThatTakesTheItemItselfDoesNotHideItsPlanks() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    SalvageRecipes.addPackedAround(craft.bench.platform, "oak_boat");
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
  }

  @Test
  void metalComesBackAtHalf() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void withoutTheAbilityAnAxeLeavesTheDropWhole() {
    craft.mutateOnly();
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_boat"))).isEqualTo(1);
  }
}
