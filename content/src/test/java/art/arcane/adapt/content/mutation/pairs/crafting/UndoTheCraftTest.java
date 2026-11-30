package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Chronos, first ability: Undo the Craft refunds a fresh craft nearly whole. */
class UndoTheCraftTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aBoatYouJustCraftedComesApartIntoMostOfItsPlanks() {
    craft.ability(AbilitySlot.FIRST, 1, UndoTheCraft.class);
    ItemRef boat = craft.prepare(FakeItem.tool("oak_boat", 1), Id.minecraft("oak_boat")).result();
    craft.dropAhead(boat);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(3);
  }

  @Test
  void theTopLevelUndoesTheWholeCraft() {
    craft.ability(AbilitySlot.FIRST, 3, UndoTheCraft.class);
    craft.dropAhead(craft.prepare(FakeItem.tool("oak_boat", 1), Id.minecraft("oak_boat")).result());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
  }

  @Test
  void aRepairRecipeForTheItemIsNotTakenForItsCraft() {
    craft.ability(AbilitySlot.FIRST, 3, UndoTheCraft.class);
    SalvageRecipes.addPackedAround(craft.bench.platform, "oak_boat");
    craft.dropAhead(craft.prepare(FakeItem.tool("oak_boat", 1), Id.minecraft("oak_boat")).result());

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
    assertThat(craft.bench.count(Id.minecraft("bone"))).isZero();
  }

  @Test
  void aBoatSomeoneElseMadeIsLeftToDeconstruction() {
    craft.ability(AbilitySlot.FIRST, 3, UndoTheCraft.class);
    craft.dropAhead(FakeItem.tool("oak_boat", 1));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isZero();
  }
}
