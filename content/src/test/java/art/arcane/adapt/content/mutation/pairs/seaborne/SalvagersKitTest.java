package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Crafting, third ability: Salvager's Kit repairs gear in sunken chests. */
class SalvagersKitTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillCrafting.class, "crafting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void damagedGearInASunkenChestIsPartlyRepaired() {
    sea.ability(AbilitySlot.THIRD, 1, SalvagersKit.class);
    FakeContainer inventory = chest(true);
    inventory.setItem(0, FakeItem.tool("iron_sword", 250).withDamage(200));

    open(inventory);

    assertThat(inventory.item(0).damage()).isEqualTo(150);
  }

  @Test
  void aChestOnLandIsLeftAlone() {
    sea.ability(AbilitySlot.THIRD, 3, SalvagersKit.class);
    FakeContainer inventory = chest(false);
    inventory.setItem(0, FakeItem.tool("iron_sword", 250).withDamage(200));

    open(inventory);

    assertThat(inventory.item(0).damage()).isEqualTo(200);
  }

  private FakeContainer chest(boolean submerged) {
    BlockPos pos = new BlockPos(3, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("chest"));
    sea.bench.world.blockEntity(pos);
    if (submerged) {
      sea.bench.world.set(new BlockPos(3, SignatureBench.Y + 1, 0), FakeBlockState.of("water"));
    }
    FakeContainer inventory = new FakeContainer(27);
    sea.bench.world.blockInventory(pos, inventory);
    return inventory;
  }

  private void open(FakeContainer inventory) {
    sea.bench.adapt.post(new InventoryOpenEvent(sea.bench.player, InventoryKind.CHEST, inventory,
        sea.bench.world.blockAt(new BlockPos(3, SignatureBench.Y, 0)), null));
  }
}
