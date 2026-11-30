package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Unarmed, third ability: Hex Punch turns a cleansed curse on punched targets. */
class HexPunchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Test
  void aCleansedBindingRootsTheNextThreePunchedTargets() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "unarmed", AbilitySlot.THIRD, HexPunch.class)).isNotNull();

    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));

    for (int i = 0; i < 3; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelHexesFivePunches() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);

    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));

    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
  }

  @Test
  void aCleanItemLeavesNoHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);

    cleanse(FakeItem.tool("iron_sword", 250).enchant("sharpness", 1));

    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  private void cleanse(ItemRef cursed) {
    bench.player.setSneaking(true);
    bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.GRINDSTONE, List.of(cursed, FakeItem.empty()),
        FakeItem.empty()));
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, FakeItem.tool("iron_sword", 250), FakeItem.empty()));
    bench.player.setSneaking(false);
  }

  private TestMob punch() {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    Moves.hit(bench, bench.player, zombie, 1D);
    return zombie;
  }
}
