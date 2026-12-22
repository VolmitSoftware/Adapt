package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Seaborne, first ability: Monsoon Fields grows and replants better while you are wet. */
class MonsoonFieldsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSeaborne.class));
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void aWetPulseGrowsCropsAroundYou() {
    bench.ability("herbalism", "seaborne", AbilitySlot.FIRST, 3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    MonsoonFields monsoon = bench.handler("herbalism", "seaborne", AbilitySlot.FIRST, MonsoonFields.class);
    monsoon.getConfig().samples = 400;
    bench.player.setInWater(true);
    List<BlockRef> field = field();

    monsoon.onTick();
    bench.advance(2);

    assertThat(field.stream().anyMatch((BlockRef crop) -> crop.state().age() > 0)).isTrue();
  }

  @Test
  void aDryPlayerGrowsNothing() {
    bench.ability("herbalism", "seaborne", AbilitySlot.FIRST, 3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    MonsoonFields monsoon = bench.handler("herbalism", "seaborne", AbilitySlot.FIRST, MonsoonFields.class);
    monsoon.getConfig().samples = 400;
    bench.world.weather(false, false);
    List<BlockRef> field = field();

    monsoon.onTick();
    bench.advance(2);

    assertThat(field.stream().allMatch((BlockRef crop) -> crop.state().age() == 0)).isTrue();
  }

  @Test
  void fromTheSecondLevelAWetSweepReplantsAStageUp() {
    bench.ability("herbalism", "seaborne", AbilitySlot.FIRST, 2);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.setInWater(true);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.set(new BlockPos(1, 60, 1), FakeBlockState.of("soul_sand"));
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("nether_wart").with("age", "7"));
    BlockRef wart = bench.world.blockAt(1, 61, 1);

    HerbalismG1Fixtures.click(bench, wart);
    bench.advance(2);

    assertThat(wart.state().age()).isEqualTo(1);
  }

  @Test
  void aWetSweepBrokenAsAWaveReplantsAStageUp() {
    FakeBreakWaves.install();
    bench.ability("herbalism", "seaborne", AbilitySlot.FIRST, 2);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.setInWater(true);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.set(new BlockPos(1, 60, 1), FakeBlockState.of("soul_sand"));
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("nether_wart").with("age", "7"));
    BlockRef wart = bench.world.blockAt(1, 61, 1);

    HerbalismG1Fixtures.click(bench, wart);
    bench.advance(20);

    assertThat(wart.state().age()).isEqualTo(1);
  }

  @Test
  void theFirstLevelReplantsWithOneStageOfGrowth() {
    bench.ability("herbalism", "seaborne", AbilitySlot.FIRST, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.setInWater(true);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("nether_wart").with("age", "7"));
    BlockRef wart = bench.world.blockAt(1, 61, 1);

    HerbalismG1Fixtures.click(bench, wart);
    bench.advance(2);

    assertThat(wart.state().age()).isEqualTo(1);
  }

  private List<BlockRef> field() {
    List<BlockRef> crops = new java.util.ArrayList<>();
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        crops.add(HerbalismG1Fixtures.wheat(bench, x, 61, z, 0));
      }
    }
    return crops;
  }
}
