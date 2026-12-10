package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Excavation, first ability: Root Hunter rolls treasure from under harvested root crops. */
class RootHunterTest {
  private static final Set<String> HARVEST = Set.of("carrots", "wheat", "potato", "carrot", "beetroot", "apple");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillExcavation.class));
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void aSweptCarrotUnearthsTreasure() {
    learn(1).getConfig().shareByLevel = new double[]{100D, 100D, 100D};

    harvest("carrots");

    assertThat(treasures()).isPositive();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aCarrotSweptAsAWaveUnearthsTreasure() {
    FakeBreakWaves.install();
    learn(1).getConfig().shareByLevel = new double[]{100D, 100D, 100D};

    harvest("carrots");
    bench.advance(20);

    assertThat(treasures()).isPositive();
  }

  @Test
  void wheatIsNoRootCrop() {
    learn(3).getConfig().shareByLevel = new double[]{100D, 100D, 100D};

    harvest("wheat");

    assertThat(treasures()).isZero();
  }

  @Test
  void withoutTreasureHunterNothingIsFound() {
    bench.ability("herbalism", "excavation", AbilitySlot.FIRST, 3);
    bench.handler("herbalism", "excavation", AbilitySlot.FIRST, RootHunter.class).getConfig().shareByLevel =
        new double[]{100D, 100D, 100D};
    bench.upgrade("herbalism", HarvestMoon.class, 1);

    harvest("carrots");

    assertThat(treasures()).isZero();
  }

  private RootHunter learn(int level) {
    bench.ability("herbalism", "excavation", AbilitySlot.FIRST, level);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.upgrade("excavation", Gravekeeper.class, 1);
    return bench.handler("herbalism", "excavation", AbilitySlot.FIRST, RootHunter.class);
  }

  private void harvest(String crop) {
    bench.world.set(new BlockPos(2, SignatureBench.Y - 1, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of(crop).with("age", "7"));
    BlockRef block = bench.world.blockAt(2, SignatureBench.Y, 0);
    HerbalismG3Tests.click(bench, block);
    bench.advance(4);
  }

  private int treasures() {
    int found = 0;
    for (FakeItemEntity item : bench.world.items()) {
      found += HARVEST.contains(item.item().type().path()) ? 0 : 1;
    }
    return found;
  }
}
