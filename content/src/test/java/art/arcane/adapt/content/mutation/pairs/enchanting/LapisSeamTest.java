package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Pickaxe, third ability: Lapis Seam pays mined lapis back at the table. */
class LapisSeamTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  @Test
  void aPlayerPlacedLapisBlockCannotMintEnchantmentCredit() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);
    bench.world.set(0, SignatureBench.Y - 1, 2, "lapis_block");
    ItemEntityRef drop = bench.world.createItemEntity(new Vec3(0.5D, SignatureBench.Y, 2.5D), new FakeItem(LAPIS, 9));
    bench.adapt.post(new BlockDropItemEvent(bench.player, bench.world.blockAt(0, SignatureBench.Y - 1, 2),
        bench.world.blockAt(0, SignatureBench.Y - 1, 2).state(), List.of(drop)));
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));
    assertThat(inventoryLapis()).isZero();
  }

  @Test
  void usingTheLastMinedStonePaysExperienceOnlyOnce() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);
    mineLapis(1);
    int before = bench.player.totalExperience();
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));
    assertThat(bench.player.totalExperience()).isEqualTo(before + 6);
    assertThat(inventoryLapis()).isOne();
  }

  @Test
  void anEnchantHandsBackOneMinedLapisAtTheFirstLevel() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "pickaxe", AbilitySlot.THIRD, LapisSeam.class)).isNotNull();
    mineLapis(6);

    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));

    assertThat(inventoryLapis()).isEqualTo(1);
  }

  @Test
  void theTopLevelHandsBackAsMuchAsTheEnchantTook() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);
    mineLapis(6);

    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));
    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));

    assertThat(inventoryLapis()).isEqualTo(6);
  }

  @Test
  void lapisAnotherFeatureTakesFromTheDropsStillCounts() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);
    bench.adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.HIGH,
        (BlockDropItemEvent e) -> e.items().clear());
    mineLapis(6);

    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));

    assertThat(inventoryLapis()).isEqualTo(3);
  }

  @Test
  void aCancelledDropCountsNothing() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);
    bench.adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.HIGH,
        (BlockDropItemEvent e) -> e.setCancelled(true));
    mineLapis(6);

    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));

    assertThat(inventoryLapis()).isZero();
  }

  @Test
  void lapisNotMinedPaysOnce() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.THIRD, 3);

    Moves.enchant(bench, FakeItem.tool("iron_pickaxe", 250), 2, 3, Map.of(Id.minecraft("efficiency"), 3));

    assertThat(inventoryLapis()).isZero();
  }

  private void mineLapis(int amount) {
    bench.world.set(0, SignatureBench.Y - 1, 2, "lapis_ore");
    ItemEntityRef drop = bench.world.createItemEntity(new Vec3(0.5D, SignatureBench.Y, 2.5D), new FakeItem(LAPIS, amount));
    bench.adapt.post(new BlockDropItemEvent(bench.player, bench.world.blockAt(0, SignatureBench.Y - 1, 2),
        bench.world.blockAt(0, SignatureBench.Y - 1, 2).state(), List.of(drop)));
  }

  private int inventoryLapis() {
    int count = 0;
    for (art.arcane.adapt.platform.item.ItemRef item : bench.player.inventory().contents()) {
      if (item != null && LAPIS.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }
}
