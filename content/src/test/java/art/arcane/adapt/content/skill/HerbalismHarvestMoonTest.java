package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismHarvestMoonTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.world().drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(SEEDS, 2)));
    player = platform.player("Farmer", 0.5D, 62D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    player.holding(FakeItem.tool("iron_hoe", 250));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void breakingARipeCropWithAHoeSweepsAndReplantsTheJoinedField() {
    masterwork();
    config().masterworkSeedsPerStage = 100;
    for (int x = 0; x < 5; x++) {
      crop(x, 0, 7);
    }
    crop(20, 0, 7);

    breakCrop(0, 0);

    for (int x = 0; x < 5; x++) {
      assertThat(block(x, 0).type()).isEqualTo(WHEAT);
      assertThat(block(x, 0).state().age()).isZero();
    }
    assertThat(block(20, 0).state().age()).isEqualTo(7);
    assertThat(dropped(WHEAT)).isEqualTo(5);
    assertThat(dropped(SEEDS)).isEqualTo(5);
    assertThat(player.inventory().mainHand().damage()).isEqualTo(5);
  }

  @Test
  void unripeCropsJoinTheFieldButAreNotHarvested() {
    masterwork();
    config().masterworkSeedsPerStage = 100;
    crop(0, 0, 7);
    crop(1, 0, 3);
    crop(2, 0, 7);

    breakCrop(0, 0);

    assertThat(block(1, 0).state().age()).isEqualTo(3);
    assertThat(block(0, 0).state().age()).isZero();
    assertThat(block(2, 0).state().age()).isZero();
    assertThat(dropped(WHEAT)).isEqualTo(2);
  }

  @Test
  void spareSeedsAreSpentGrowingTheLeastGrownCrops() {
    masterwork();
    config().masterworkSeedsPerStage = 3;
    crop(0, 0, 7);
    crop(1, 0, 7);
    crop(2, 0, 7);
    crop(3, 0, 5);

    breakCrop(0, 0);

    assertThat(block(0, 0).state().age() + block(1, 0).state().age() + block(2, 0).state().age()).isEqualTo(1);
    assertThat(block(3, 0).state().age()).isEqualTo(5);
    assertThat(dropped(SEEDS)).isZero();
    assertThat(dropped(WHEAT)).isEqualTo(3);
  }

  @Test
  void theSweepStopsAtTheConfiguredCropCount() {
    masterwork();
    config().masterworkSweepCrops = 2;
    for (int x = 0; x < 6; x++) {
      crop(x, 0, 7);
    }

    breakCrop(0, 0);

    int replanted = 0;
    for (int x = 1; x < 6; x++) {
      replanted += block(x, 0).state().age() < 7 ? 1 : 0;
    }
    assertThat(replanted).isEqualTo(2);
    assertThat(block(0, 0).state().age()).isZero();
    assertThat(player.inventory().mainHand().damage()).isEqualTo(3);
  }

  @Test
  void theSweepNeverSpendsMoreDurabilityThanTheHoeHas() {
    masterwork();
    player.holding(FakeItem.tool("iron_hoe", 3));
    for (int x = 0; x < 6; x++) {
      crop(x, 0, 7);
    }

    breakCrop(0, 0);

    int replanted = 0;
    for (int x = 1; x < 6; x++) {
      replanted += block(x, 0).state().age() < 7 ? 1 : 0;
    }
    assertThat(replanted).isEqualTo(1);
    assertThat(block(0, 0).state().age()).isZero();
    assertThat(player.inventory().mainHand().damage()).isEqualTo(2);
  }

  @Test
  void nothingIsSweptWithoutAHoe() {
    masterwork();
    player.holding(FakeItem.of("stick"));
    crop(0, 0, 7);
    crop(1, 0, 7);

    breakCrop(0, 0);

    assertThat(block(1, 0).state().age()).isEqualTo(7);
  }

  @Test
  void nothingIsSweptWithoutMasterwork() {
    crop(0, 0, 7);
    crop(1, 0, 7);

    breakCrop(0, 0);

    assertThat(block(1, 0).state().age()).isEqualTo(7);
    assertThat(player.inventory().mainHand().damage()).isZero();
  }

  @Test
  void nothingIsSweptWhereProtectionRefusesTheBreak() {
    masterwork();
    crop(0, 0, 7);
    crop(1, 0, 7);
    platform.protection().deny(true);

    adapt.post(new BlockBreakEvent(player, block(0, 0), true, 0));

    assertThat(block(1, 0).state().age()).isEqualTo(7);
  }

  @Test
  void theSweepFollowsItsKindOneBlockUpOrDownAndStopsAtAnotherCrop() {
    masterwork();
    config().masterworkSeedsPerStage = 100;
    crop(0, 0, 7);
    platform.world().set(new BlockPos(0, 62, 1), FakeBlockState.of("wheat").with("age", "7"));
    platform.world().set(new BlockPos(1, 61, 0), FakeBlockState.of("carrots").with("age", "7"));
    crop(2, 0, 7);

    breakCrop(0, 0);

    assertThat(platform.world().blockAt(0, 62, 1).state().age()).isZero();
    assertThat(block(1, 0).state().age()).isEqualTo(7);
    assertThat(block(2, 0).state().age()).isEqualTo(7);
    assertThat(dropped(WHEAT)).isEqualTo(2);
  }

  @Test
  void aBreakInALargeFieldSweepsTheStatedCropCountBesidesTheBrokenCrop() {
    masterwork();
    player.holding(FakeItem.tool("netherite_hoe", 2031));
    for (int x = 0; x < 25; x++) {
      for (int z = 0; z < 25; z++) {
        crop(x, z, 7);
      }
    }

    breakCrop(0, 0);

    int ripe = 0;
    for (int x = 0; x < 25; x++) {
      for (int z = 0; z < 25; z++) {
        ripe += block(x, z).state().age() == 7 ? 1 : 0;
      }
    }
    assertThat(ripe).isEqualTo(625 - 1 - config().masterworkSweepCrops);
  }

  private void breakCrop(int x, int z) {
    BlockRef origin = block(x, z);
    adapt.post(new BlockBreakEvent(player, origin, true, 0));
  }

  private int dropped(Id type) {
    int total = 0;
    for (FakeItemEntity item : platform.world().items()) {
      ItemRef stack = item.item();
      if (stack.type().equals(type)) {
        total += stack.amount();
      }
    }
    return total;
  }

  private BlockRef block(int x, int z) {
    return platform.world().blockAt(x, 61, z);
  }

  private void crop(int x, int z, int age) {
    platform.world().set(new BlockPos(x, 61, z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
  }

  private SkillHerbalism.Config config() {
    return (SkillHerbalism.Config) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism").getConfig();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism"))).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
