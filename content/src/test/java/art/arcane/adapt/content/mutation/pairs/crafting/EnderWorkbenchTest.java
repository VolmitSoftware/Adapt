package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Rift, first ability: Ender Workbench lends ender chest stacks to an open table. */
class EnderWorkbenchTest {
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillRift.class, "rift");
    craft.bench.player.enderChest().setItem(0, CraftingBench.item("diamond", 5));
    craft.bench.player.enderChest().setItem(12, CraftingBench.item("emerald", 3));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void openingATableLendsTheFirstEnderSlotsAndClosingReturnsTheRest() {
    craft.ability(AbilitySlot.FIRST, 1, EnderWorkbench.class);

    open();
    assertThat(craft.bench.player.inventory().contains(DIAMOND, 5)).isTrue();
    assertThat(craft.bench.player.inventory().contains(Id.minecraft("emerald"), 1)).isFalse();
    craft.bench.player.inventory().removeItem(DIAMOND, 2);
    craft.bench.adapt.post(new InventoryCloseEvent(craft.bench.player, InventoryKind.WORKBENCH));

    assertThat(craft.bench.player.enderChest().item(0).amount()).isEqualTo(3);
    assertThat(craft.bench.player.inventory().contains(DIAMOND, 1)).isFalse();
  }

  @Test
  void theSecondLevelReachesEighteenSlots() {
    craft.ability(AbilitySlot.FIRST, 2, EnderWorkbench.class);

    open();

    assertThat(craft.bench.player.inventory().contains(Id.minecraft("emerald"), 3)).isTrue();
  }

  @Test
  void otherMenusLendNothing() {
    craft.ability(AbilitySlot.FIRST, 3, EnderWorkbench.class);

    craft.bench.adapt.post(new InventoryOpenEvent(craft.bench.player, InventoryKind.CHEST, new FakeInventory(), null, null));

    assertThat(craft.bench.player.inventory().contains(DIAMOND, 1)).isFalse();
  }

  private void open() {
    craft.bench.adapt.post(new InventoryOpenEvent(craft.bench.player, InventoryKind.WORKBENCH, new FakeInventory(), null, null));
  }
}
