package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Golemancy, second ability: Overflow Cart sends drops that do not fit to a Gatherer golem. */
class OverflowCartTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillGolemancy.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFullInventoryOverflows() {
    fill();

    assertThat(OverflowCart.overflows(axes.bench.player, drop())).isTrue();
  }

  @Test
  void roomInTheInventoryDoesNotOverflow() {
    assertThat(OverflowCart.overflows(axes.bench.player, drop())).isFalse();
  }

  @Test
  void withoutAGathererTheDropStaysPut() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 3);
    fill();
    BlockDropItemEvent event = drop();
    ItemEntityRef item = event.items().get(0);
    double before = item.location().x();

    axes.bench.adapt.post(event);

    assertThat(item.location().x()).isEqualTo(before);
  }

  private void fill() {
    for (int slot = 0; slot < axes.bench.player.inventory().size(); slot++) {
      if (axes.bench.player.inventory().item(slot) == null || axes.bench.player.inventory().item(slot).isEmpty()) {
        axes.bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("cobblestone"), 64));
      }
    }
  }

  private BlockDropItemEvent drop() {
    BlockRef block = axes.bench.world.blockAt(2, 61, 0);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(new FakeItemEntity(block.location(), new FakeItem(Id.minecraft("oak_log"), 1)));
    return new BlockDropItemEvent(axes.bench.player, block, FakeBlockState.of("oak_log"), items);
  }
}
