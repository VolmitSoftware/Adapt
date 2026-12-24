package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeFurnace;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** One right click on an animal reaches the bottle as an entity click and then a block click behind it. */
class ChronosBottleClickTest {
  private static final BlockPos FURNACE = new BlockPos(3, 61, 0);
  private static final int BABY_AGE = -24_000;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private FakeLiving calf;
  private FakeFurnace furnace;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    profile.getData().getSkillLine("chronos").setAdaptation(adaptation(), 5);
    calf = platform.world().add(new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    platform.host().animals().setAge(calf, BABY_AGE);
    platform.world().set(FURNACE.x(), FURNACE.y(), FURNACE.z(), "furnace");
    furnace = platform.world().furnace(FURNACE);
    furnace.setSmelting(FakeItem.of("iron_ore"));
    furnace.setCookTimeTotal(200);
    furnace.setCookTime(0);
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1})
  void oneClickOnAnAnimalSpendsOnTheAnimalAndNotOnTheBlockBehindIt(int lag) {
    clickCalf();
    double afterCalf = stored();
    platform.scheduler().advance(lag);
    clickFurnace();

    assertThat(afterCalf).isLessThan(60D);
    assertThat(platform.host().animals().age(calf)).isGreaterThan(BABY_AGE);
    // A carried bottle recharges by the clock, so it may hold a little more by now.
    assertThat(stored()).isGreaterThanOrEqualTo(afterCalf);
    assertThat(furnace.cookTime()).isZero();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1})
  void aClickOnTheBlockFourTicksAfterTheAnimalSpendsAgain(int lag) {
    clickCalf();
    platform.scheduler().advance(lag);
    clickFurnace();
    double afterEcho = stored();
    platform.scheduler().advance(4 - lag);
    clickFurnace();

    assertThat(stored()).isLessThan(afterEcho);
    assertThat(furnace.cookTime()).isPositive();
  }

  @Test
  void aHeldClickOnAnAnimalKeepsSpendingOnIt() {
    clickCalf();
    double afterFirst = stored();
    int ageAfterFirst = platform.host().animals().age(calf);
    platform.scheduler().advance(4);
    clickCalf();

    assertThat(stored()).isLessThan(afterFirst);
    assertThat(platform.host().animals().age(calf)).isGreaterThan(ageAfterFirst);
  }

  @Test
  void aMasterworkedClickOnASlowedMobStopsItForTwentySeconds() {
    masterwork();
    FakeLiving zombie = slowedZombie();

    adapt.post(new PlayerInteractEntityEvent(player, zombie, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(zombie.effect(ChronosTime.slowEffect()).amplifier()).isEqualTo(10);
    assertThat(stored()).isEqualTo(40D);
  }

  @Test
  void aMasterworkedClickOnADyingSlowedMobSpendsNothing() {
    masterwork();
    FakeLiving zombie = slowedZombie();
    zombie.setHealth(0D);

    adapt.post(new PlayerInteractEntityEvent(player, zombie, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(zombie.effect(ChronosTime.slowEffect()).amplifier()).isZero();
    assertThat(stored()).isEqualTo(60D);
  }

  private FakeLiving slowedZombie() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 61D, 2.5D)));
    zombie.addEffect(EffectInstance.of(ChronosTime.slowEffect(), 1200, 0));
    return zombie;
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    Skill<?> chronos = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    assertThat(SkillMasterworks.masterwork(profile.getData(), chronos)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private void clickCalf() {
    adapt.post(new PlayerInteractEntityEvent(player, calf, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
  }

  private void clickFurnace() {
    BlockRef block = platform.world().blockAt(FURNACE.x(), FURNACE.y(), FURNACE.z());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.WEST, new Vec3(3D, 61.5D, 0.5D), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand());
  }

  private static ChronosTimeInABottle adaptation() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ChronosTimeInABottle found) {
        return found;
      }
    }
    throw new IllegalStateException("Time in a Bottle is not registered");
  }
}
