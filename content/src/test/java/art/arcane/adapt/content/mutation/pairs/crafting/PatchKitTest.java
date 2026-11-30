package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Blocking, second ability: Patch Kit mends shields in the grid. */
class PatchKitTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void twoPlanksMendFiftyAtTheFirstLevel() {
    craft.ability(AbilitySlot.SECOND, 1, PatchKit.class);

    ItemRef mended = patch("planks-2", CraftingBench.item("oak_planks"), CraftingBench.item("oak_planks"));

    assertThat(mended.damage()).isEqualTo(150);
  }

  @Test
  void anIngotMendsAHundredAtTheTopLevel() {
    craft.ability(AbilitySlot.SECOND, 3, PatchKit.class);

    assertThat(patch("iron-1", CraftingBench.item("iron_ingot")).damage()).isEqualTo(100);
  }

  @Test
  void anUndamagedShieldShowsNoResult() {
    craft.ability(AbilitySlot.SECOND, 3, PatchKit.class);

    ItemRef result = craft.prepare(FakeItem.tool("shield", 336), Id.adapt(PatchKit.RECIPE_PREFIX + "iron-1"),
        FakeItem.tool("shield", 336), CraftingBench.item("iron_ingot")).result();

    assertThat(result.isEmpty()).isTrue();
  }

  private ItemRef patch(String recipe, ItemRef... patches) {
    ItemRef shield = FakeItem.tool("shield", 336);
    shield.setDamage(200);
    ItemRef[] grid = new ItemRef[patches.length + 1];
    grid[0] = shield;
    System.arraycopy(patches, 0, grid, 1, patches.length);
    return craft.prepare(FakeItem.tool("shield", 336), Id.adapt(PatchKit.RECIPE_PREFIX + recipe), grid).result();
  }
}
