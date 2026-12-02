package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Enchanting, second ability: Unpicked Runes can return an enchantment as a book. */
class UnpickedRunesTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillEnchanting.class, "enchanting");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anEnchantedPieceGivesItsMaterialsAndABook() {
    UnpickedRunes runes = craft.ability(AbilitySlot.SECOND, 1, UnpickedRunes.class);
    runes.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    ItemRef block = CraftingBench.item("iron_block");
    block.setEnchantment(Id.minecraft("unbreaking"), 3);
    block.setEnchantment(Id.minecraft("mending"), 1);
    craft.dropAhead(block);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
    assertThat(book().storedEnchantments()).containsExactly(Map.entry(Id.minecraft("mending"), 1));
  }

  @Test
  void theTopLevelKeepsTheHighestEnchantment() {
    UnpickedRunes runes = craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    runes.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    ItemRef block = CraftingBench.item("iron_block");
    block.setEnchantment(Id.minecraft("unbreaking"), 3);
    block.setEnchantment(Id.minecraft("mending"), 1);
    craft.dropAhead(block);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(book().storedEnchantments()).containsExactly(Map.entry(Id.minecraft("unbreaking"), 3));
  }

  @Test
  void withConfirmationOnTheFirstClickOnlyAsks() {
    UnpickedRunes runes = craft.ability(AbilitySlot.SECOND, 1, UnpickedRunes.class);
    runes.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("crafting", "crafting/deconstruction", 1, CraftingDeconstruction.class);
    craft.bench.profile.getData().getPreferences().set(CraftingDeconstruction.ID.toString(), "confirmation", "ON");
    ItemRef block = CraftingBench.item("iron_block");
    block.setEnchantment(Id.minecraft("mending"), 1);
    craft.dropAhead(block);

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isZero();

    craft.sneakUse(craft.bench.player.inventory().mainHand());

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void aPlainPieceIsLeftToDeconstruction() {
    craft.ability(AbilitySlot.SECOND, 3, UnpickedRunes.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    craft.sneakUse(FakeItem.tool("shears", 238));

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
  }

  private ItemRef book() {
    for (FakeItemEntity item : craft.bench.world.items()) {
      if (item.isValid() && item.item().type().equals(Id.minecraft("enchanted_book"))) {
        return item.item();
      }
    }
    throw new AssertionError("no book dropped");
  }
}
