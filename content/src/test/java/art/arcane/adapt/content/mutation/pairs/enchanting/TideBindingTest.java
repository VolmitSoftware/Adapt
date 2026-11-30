package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Seaborne, third ability: Tide Binding pairs Riptide with Loyalty or Channeling under water. */
class TideBindingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id RIPTIDE = Id.minecraft("riptide");

  @Test
  void riptideJoinsLoyaltyUnderWaterForSevenLevelsAtTheFirstLevel() {
    bench.ability("enchanting", "seaborne", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "seaborne", AbilitySlot.THIRD, TideBinding.class)).isNotNull();
    FakeInventory anvil = setUp("loyalty", true);

    transfer();

    assertThat(anvil.item(0).enchantments()).containsKey(RIPTIDE);
    assertThat(bench.player.level()).isEqualTo(3);
  }

  @Test
  void channelingPairsOnlyFromTheSecondLevel() {
    bench.ability("enchanting", "seaborne", AbilitySlot.THIRD, 1);
    FakeInventory anvil = setUp("channeling", true);

    transfer();

    assertThat(anvil.item(0).enchantments()).doesNotContainKey(RIPTIDE);
  }

  @Test
  void outOfWaterNothingJoins() {
    bench.ability("enchanting", "seaborne", AbilitySlot.THIRD, 3);
    FakeInventory anvil = setUp("loyalty", false);

    transfer();

    assertThat(anvil.item(0).enchantments()).doesNotContainKey(RIPTIDE);
  }

  private FakeInventory setUp(String partner, boolean wet) {
    bench.platform.items().conflicting(RIPTIDE, Id.minecraft("loyalty"));
    bench.platform.items().conflicting(RIPTIDE, Id.minecraft("channeling"));
    FakeInventory anvil = new FakeInventory();
    anvil.setItem(0, FakeItem.tool("trident", 250).enchant(partner, 1));
    anvil.setItem(1, Moves.book("riptide", 2));
    bench.player.openMenu(anvil, bench.player.location());
    bench.player.setInWater(wet);
    bench.player.setLevel(10);
    return anvil;
  }

  private void transfer() {
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.ANVIL, InventoryKind.ANVIL, 0, 0,
        SlotKind.CRAFTING, ClickKind.RIGHT, InventoryAction.PICKUP_HALF, -1, bench.player.openMenuInventory().item(0), FakeItem.empty()));
  }
}
