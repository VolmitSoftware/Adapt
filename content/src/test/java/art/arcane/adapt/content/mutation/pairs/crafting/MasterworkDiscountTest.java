package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Enchanting, third ability: Masterwork Discount lowers anvil costs for Masterwork gear. */
class MasterworkDiscountTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void masterworkGearCostsOneLevelLessAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, MasterworkDiscount.class);

    int plain = cost(FakeItem.tool("iron_pickaxe", 250), 10);

    assertThat(cost(Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), 10)).isEqualTo(plain - 1);
  }

  @Test
  void theDiscountNeverTakesTheCostBelowOne() {
    craft.ability(AbilitySlot.THIRD, 3, MasterworkDiscount.class);

    assertThat(cost(Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), 3)).isEqualTo(1);
  }

  @Test
  void withoutTheAbilityMasterworkGearPaysTheSame() {
    craft.mutateOnly();
    int plain = cost(FakeItem.tool("iron_pickaxe", 250), 10);

    assertThat(cost(Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30), 10)).isEqualTo(plain);
  }

  private int cost(ItemRef gear, int levels) {
    return craft.bench.adapt.post(new PrepareAnvilEvent(craft.bench.player, InventoryKind.ANVIL,
        List.of(gear, FakeItem.of("iron_ingot")), gear.copy(), "", levels)).repairCost();
  }
}
