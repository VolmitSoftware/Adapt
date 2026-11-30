package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Pickaxe, first ability: Grid Smelter smelts raw ore in the grid for coal. */
class GridSmelterTest {
  private static final Id RAW_IRON = Id.minecraft("raw_iron");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theSmeltRecipesAreRegistered() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);

    assertThat(craft.bench.platform.recipes().registered()).contains(GridSmelter.key(RAW_IRON));
  }

  @Test
  void eightSmeltsBurnOneCoalAtTheFirstLevel() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal", 2));

    for (int smelt = 0; smelt < 8; smelt++) {
      smelt();
    }

    assertThat(craft.bench.count(Id.minecraft("coal"))).isEqualTo(1);
  }

  @Test
  void withNoCoalLeftTheGridStopsSmelting() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    for (int smelt = 0; smelt < 8; smelt++) {
      assertThat(smelt().isCancelled()).isFalse();
    }

    assertThat(smelt().isCancelled()).isTrue();
  }

  private CraftItemEvent smelt() {
    return craft.craft(CraftingBench.item("iron_ingot"), GridSmelter.key(RAW_IRON), CraftingBench.item("raw_iron"));
  }
}
