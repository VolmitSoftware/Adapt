package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Discovery, second ability: Relic Grind turns found gear into books at the grindstone. */
class RelicGrindTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void foundGearGivesUpABookAtTheFirstLevel() {
    bench.ability("enchanting", "discovery", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "discovery", AbilitySlot.SECOND, RelicGrind.class)).isNotNull();

    grind(find(sword()));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isGreaterThanOrEqualTo(1);
  }

  @Test
  void theTopLevelGivesUpTwoBooks() {
    bench.ability("enchanting", "discovery", AbilitySlot.SECOND, 3);

    grind(find(sword()));

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isGreaterThanOrEqualTo(2);
  }

  @Test
  void gearThatWasNotFoundGivesNothing() {
    bench.ability("enchanting", "discovery", AbilitySlot.SECOND, 3);

    grind(sword());

    assertThat(bench.count(Id.minecraft("enchanted_book"))).as("only Grindstone Recovery's own roll").isLessThanOrEqualTo(1);
  }

  @Test
  void aRefusedTakeWithTheRelicLiftedBackGivesNoBooks() {
    bench.ability("enchanting", "discovery", AbilitySlot.SECOND, 3);
    ItemRef relic = find(sword());
    for (int i = 0; i < 10; i++) {
      FakeInventory grindstone = new FakeInventory();
      grindstone.setItem(0, relic);
      ItemRef result = FakeItem.tool("iron_sword", 250);
      grindstone.setItem(2, result);
      bench.player.openMenu(grindstone, bench.player.location());
      bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
          SlotKind.RESULT, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, result, FakeItem.empty()));
      grindstone.setItem(0, null);
      grindstone.setItem(2, null);
      bench.player.inventory().setCursor(relic);
      bench.advance(2);
      bench.player.inventory().setCursor(null);
    }

    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }

  private static ItemRef sword() {
    return FakeItem.tool("iron_sword", 250).enchant("sharpness", 3).enchant("looting", 2);
  }

  private ItemRef find(ItemRef gear) {
    FakeInventory chest = new FakeInventory();
    chest.setItem(0, gear);
    bench.world.set(3, SignatureBench.Y, 0, "chest");
    bench.world.blockInventory(new BlockPos(3, SignatureBench.Y, 0), chest);
    bench.adapt.post(new PlayerLootGenerateEvent(bench.player, new Loc(bench.world, 3D, SignatureBench.Y, 0D, 0F, 0F)));
    bench.advance(2);
    return chest.item(0);
  }

  private void grind(ItemRef piece) {
    FakeInventory grindstone = new FakeInventory();
    grindstone.setItem(0, piece);
    ItemRef result = piece.copy();
    for (Id enchant : List.copyOf(piece.enchantments().keySet())) {
      result.removeEnchantment(enchant);
    }
    grindstone.setItem(2, result);
    bench.player.openMenu(grindstone, bench.player.location());
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty()));
    grindstone.setItem(0, null);
    grindstone.setItem(2, null);
    bench.player.inventory().setCursor(result.copy());
    bench.advance(2);
  }
}
