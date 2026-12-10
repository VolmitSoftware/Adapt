package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockFace;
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

/** Enchanting leading Agility, second ability: Grindstone Spring banks ground boots as air dashes. */
class GrindstoneSpringTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void groundBootsBankDashesUpToTheFirstLevelCap() {
    bench.ability("enchanting", "agility", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "agility", AbilitySlot.SECOND, GrindstoneSpring.class)).isNotNull();
    grind(FakeItem.tool("iron_boots", 195).enchant("protection", 4));

    assertThat(dash()).isTrue();
    assertThat(dash()).isTrue();
    assertThat(dash()).isFalse();
  }

  @Test
  void theTopLevelBanksEveryLevelRemoved() {
    bench.ability("enchanting", "agility", AbilitySlot.SECOND, 3);
    grind(FakeItem.tool("iron_boots", 195).enchant("protection", 4));

    for (int i = 0; i < 4; i++) {
      assertThat(dash()).isTrue();
    }
    assertThat(dash()).isFalse();
  }

  @Test
  void groundSwordsBankNothing() {
    bench.ability("enchanting", "agility", AbilitySlot.SECOND, 3);
    grind(FakeItem.tool("iron_sword", 250).enchant("sharpness", 4));

    assertThat(dash()).isFalse();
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

  private boolean dash() {
    bench.player.setSneaking(true);
    bench.player.setOnGround(false);
    bench.player.setVelocity(new art.arcane.adapt.platform.value.Vec3(0D, 0D, 0D));
    bench.advance(5);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    return bench.player.velocity().length() > 0.5D;
  }
}
