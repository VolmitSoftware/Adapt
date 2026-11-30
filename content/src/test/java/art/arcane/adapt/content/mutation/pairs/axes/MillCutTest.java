package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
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

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;
import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Crafting, second ability: Mill Cut turns felled logs into planks in your inventory. */
class MillCutTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFelledLogComesToTheInventoryAsFourPlanks() {
    axes.bench.ability("axes", "crafting", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.handler("axes", "crafting", AbilitySlot.SECOND, MillCut.class).getConfig().logsPerSticksByLevel =
        new int[]{1000, 1000, 1000};

    drop(true);

    assertThat(axes.bench.count(PLANKS)).isEqualTo(4);
    assertThat(axes.bench.count(Id.minecraft("oak_log"))).isZero();
  }

  @Test
  void aLuckyLogAddsTwoSticks() {
    axes.bench.ability("axes", "crafting", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.handler("axes", "crafting", AbilitySlot.SECOND, MillCut.class).getConfig().logsPerSticksByLevel =
        new int[]{1, 1, 1};

    drop(true);

    assertThat(axes.bench.count(STICK)).isEqualTo(2);
  }

  @Test
  void aLogBrokenByHandStaysALog() {
    axes.bench.ability("axes", "crafting", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);

    drop(false);

    assertThat(axes.bench.count(PLANKS)).isZero();
  }

  @Test
  void planksAreFoundForEveryKindOfWood() {
    assertThat(MillCut.planksOf(Id.minecraft("stripped_birch_log"))).isEqualTo(Id.minecraft("birch_planks"));
    assertThat(MillCut.planksOf(Id.minecraft("crimson_stem"))).isEqualTo(Id.minecraft("crimson_planks"));
    assertThat(MillCut.planksOf(Id.minecraft("bamboo_block"))).isEqualTo(Id.minecraft("bamboo_planks"));
  }

  private void drop(boolean felled) {
    BlockRef block = axes.bench.world.blockAt(2, 61, 0);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(new FakeItemEntity(block.location(), new FakeItem(Id.minecraft("oak_log"), 1)));
    if (felled) {
      VEIN_MINED.add(block);
    }
    try {
      axes.bench.adapt.post(new BlockDropItemEvent(axes.bench.player, block, FakeBlockState.of("oak_log"), items));
    } finally {
      VEIN_MINED.remove(block);
    }
  }
}
