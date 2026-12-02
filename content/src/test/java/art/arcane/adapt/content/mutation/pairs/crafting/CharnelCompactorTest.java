package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Trag'oul, third ability: Charnel Compactor presses bones and flesh, and bone blocks make globes. */
class CharnelCompactorTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTragOul.class, "tragoul");
    craft.bench.world.set(new BlockPos(0, 62, 2), FakeBlockState.of("crafting_table"));
    craft.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void bonesAndFleshPressIntoBlocksAndLeather() {
    craft.ability(AbilitySlot.THIRD, 1, CharnelCompactor.class);
    craft.learn("crafting", "crafting/compactor", 1, CraftingCompactor.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("bone", 7));
    craft.bench.player.inventory().addItem(CraftingBench.item("rotten_flesh", 5));

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isEqualTo(2);
    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("leather"))).isEqualTo(2);
    assertThat(craft.bench.count(Id.minecraft("rotten_flesh"))).isEqualTo(1);
  }

  @Test
  void aNamedBoneIsNeverPressed() {
    craft.ability(AbilitySlot.THIRD, 1, CharnelCompactor.class);
    craft.learn("crafting", "crafting/compactor", 1, CraftingCompactor.class);
    ItemRef relic = CraftingBench.item("bone");
    relic.setDisplayName("Relic");
    craft.bench.player.inventory().setItem(9, relic);
    craft.bench.player.inventory().setItem(10, CraftingBench.item("bone", 3));

    swap();

    ItemRef kept = craft.bench.player.inventory().item(9);
    assertThat(kept.type()).isEqualTo(Id.minecraft("bone"));
    assertThat(kept.hasDisplayName()).isTrue();
    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("bone_block"))).isEqualTo(1);
  }

  @Test
  void nineBlocksAlwaysMakeAGlobeAtTheTopLevel() {
    craft.ability(AbilitySlot.THIRD, 3, CharnelCompactor.class);
    craft.learn("crafting", "crafting/compactor", 1, CraftingCompactor.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("bone", 27));

    swap();

    int globes = 0;
    for (ItemRef item : craft.bench.player.inventory().contents()) {
      if (Globes.blood(item) != null) {
        globes++;
      }
    }
    assertThat(globes).isEqualTo(1);
  }

  @Test
  void withoutTheCompactorNothingIsPressed() {
    craft.ability(AbilitySlot.THIRD, 3, CharnelCompactor.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("bone", 9));

    swap();

    assertThat(craft.bench.count(Id.minecraft("bone"))).isEqualTo(9);
  }

  private void swap() {
    craft.bench.adapt.post(new PlayerSwapHandItemsEvent(craft.bench.player, FakeItem.empty(), FakeItem.empty()));
  }
}
