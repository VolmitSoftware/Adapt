package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, second ability: natural ripe crops drop experience when harvested. */
class HarvestLessonsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void threeNaturalRipeCropsPayAPointAtTheFirstLevel() {
    learn(1);

    for (int x = 0; x < 3; x++) {
      bench.breakBlock(wheat(x, 7));
    }

    assertThat(points()).isEqualTo(1);
  }

  @Test
  void theTopLevelPaysAPointPerCrop() {
    learn(3);

    for (int x = 0; x < 3; x++) {
      bench.breakBlock(wheat(x, 7));
    }

    assertThat(points()).isEqualTo(3);
  }

  @Test
  void aBoneMealedCropPaysNothing() {
    learn(3);
    BlockRef crop = wheat(0, 7);
    XpProvenance.recordBonemeal(crop);

    bench.breakBlock(crop);

    assertThat(points()).isZero();
  }

  @Test
  void anAdaptGrownCropPaysNothing() {
    learn(3);
    BlockRef crop = wheat(0, 7);
    GrownLedger.markGrown(crop);

    bench.breakBlock(crop);

    assertThat(points()).isZero();
  }

  @Test
  void anUnripeCropPaysNothing() {
    learn(3);

    bench.breakBlock(wheat(0, 4));

    assertThat(points()).isZero();
  }

  @Test
  void theMinuteCapHoldsThePayout() {
    HarvestLessons lessons = learn(3);
    lessons.getConfig().maxPointsPerMinute = 2;

    for (int x = 0; x < 6; x++) {
      bench.breakBlock(wheat(x, 7));
    }

    assertThat(points()).isEqualTo(2);
  }

  @Test
  void aHarvestMoonSweepPaysEachCropOnce() {
    learn(3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    BlockRef first = null;
    for (int x = 0; x < 6; x++) {
      BlockRef crop = wheat(x, 7);
      first = first == null ? crop : first;
    }

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), first, BlockFace.UP, first.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(points()).isEqualTo(6);
  }

  @Test
  void noOrbsWithoutTheMutation() {
    for (int x = 0; x < 3; x++) {
      bench.breakBlock(wheat(x, 7));
    }

    assertThat(points()).isZero();
  }

  private HarvestLessons learn(int level) {
    bench.ability("discovery", "herbalism", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "herbalism", AbilitySlot.SECOND, HarvestLessons.class);
  }

  private BlockRef wheat(int x, int age) {
    bench.world.set(new BlockPos(x, Y - 1, 2), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(x, Y, 2), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
    return bench.world.blockAt(x, Y, 2);
  }

  private int points() {
    int total = 0;
    for (int amount : bench.world.experience()) {
      total += amount;
    }
    return total;
  }
}
