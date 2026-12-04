package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The Compactor turns full stacks into blocks without ever losing an item, even with a full inventory. */
class CraftingCompactorItemsTest {
  private static final Id INGOT = Id.minecraft("iron_ingot");
  private static final Id BLOCK = Id.minecraft("iron_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillCrafting.class));
    bench.world.set(new BlockPos(0, 62, 2), FakeBlockState.of("crafting_table"));
    bench.player.setSneaking(true);
    bench.profile.getData().getSkillLine("crafting")
        .setAdaptation(bench.registry.getAdaptation(CraftingCompactor.ID), 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStackOfIngotsBecomesSevenBlocksAndOneIngot() {
    bench.player.holding(item("stick", 1));
    bench.player.inventory().setItem(5, item("iron_ingot", 64));

    swap();

    assertThat(bench.count(BLOCK)).isEqualTo(7);
    assertThat(bench.count(INGOT)).isEqualTo(1);
    assertThat(bench.count(Id.minecraft("stick"))).isEqualTo(1);
  }

  @Test
  void blocksThatDoNotFitAreDroppedNotLost() {
    for (int slot = 0; slot < 36; slot++) {
      bench.player.inventory().setItem(slot, item(slot < 2 ? "iron_ingot" : "cobblestone", 64));
    }

    swap();

    int dropped = 0;
    for (FakeItemEntity entity : bench.world.items()) {
      if (entity.item().type().equals(BLOCK)) {
        dropped += entity.item().amount();
      }
    }
    int ingots = bench.count(INGOT);
    int blocks = bench.count(BLOCK) + dropped;
    assertThat(blocks).isEqualTo(14);
    assertThat(ingots + blocks * 9).isEqualTo(128);
  }

  @Test
  void withoutAFullStackNothingIsTaken() {
    bench.player.inventory().setItem(5, item("iron_ingot", 63));

    swap();

    assertThat(bench.count(INGOT)).isEqualTo(63);
    assertThat(bench.count(BLOCK)).isZero();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Nothing to compact"));
  }

  private void swap() {
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), FakeItem.empty()));
  }

  private static ItemRef item(String path, int amount) {
    ItemRef item = FakeItem.of(path);
    item.setAmount(amount);
    return item;
  }
}
