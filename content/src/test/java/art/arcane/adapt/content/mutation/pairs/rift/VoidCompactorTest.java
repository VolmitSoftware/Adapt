package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Crafting, first ability: Void Compactor compacts full materials in the ender chest. */
class VoidCompactorTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArmedMagnetCompactsAFullStackInTheEnderChest() {
    VoidCompactor compactor = learn(1);
    bench.player.setSneaking(true);
    bench.player.enderChest().addItem(new FakeItem(IRON, 64));
    bench.player.enderChest().addItem(new FakeItem(IRON, 10));

    pass(compactor);

    assertThat(count(bench.player.enderChest(), IRON_BLOCK)).isEqualTo(8);
    assertThat(count(bench.player.enderChest(), IRON)).isEqualTo(2);
  }

  @Test
  void lessThanAFullStackStaysLoose() {
    VoidCompactor compactor = learn(3);
    bench.player.setSneaking(true);
    bench.player.enderChest().addItem(new FakeItem(IRON, 63));

    pass(compactor);

    assertThat(count(bench.player.enderChest(), IRON)).isEqualTo(63);
  }

  @Test
  void anUnarmedMagnetLeavesTheChestAlone() {
    VoidCompactor compactor = learn(3);
    bench.player.enderChest().addItem(new FakeItem(IRON, 64));

    pass(compactor);

    assertThat(count(bench.player.enderChest(), IRON)).isEqualTo(64);
  }

  @Test
  void withoutAMagnetNothingIsCompacted() {
    bench.ability("rift", "crafting", AbilitySlot.FIRST, 3);
    VoidCompactor compactor = bench.handler("rift", "crafting", AbilitySlot.FIRST, VoidCompactor.class);
    bench.player.setSneaking(true);
    bench.player.enderChest().addItem(new FakeItem(IRON, 64));

    pass(compactor);

    assertThat(count(bench.player.enderChest(), IRON)).isEqualTo(64);
  }

  private VoidCompactor learn(int level) {
    bench.ability("rift", "crafting", AbilitySlot.FIRST, level);
    bench.upgrade("rift", PocketRealm.class, 1);
    return bench.handler("rift", "crafting", AbilitySlot.FIRST, VoidCompactor.class);
  }

  private void pass(VoidCompactor compactor) {
    compactor.onTick();
    bench.advance(1);
  }

  private static int count(InventoryRef inventory, Id type) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }
}
