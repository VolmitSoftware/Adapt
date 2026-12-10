package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.ThrowingPresentation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PickaxeMasterworkReachMiningTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    player.setOnGround(true);
    player.setGameMode(GameMode.SURVIVAL);
    player.withoutAttributes(Attributes.BLOCK_INTERACTION_RANGE);
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private void swing() {
    adapt.post(new PlayerAnimationEvent(player, PlayerAnimationEvent.Animation.ARM_SWING));
  }

  private BlockRef stoneAt(int z) {
    world.set(0, 62, z, "stone");
    return world.blockAt(0, 62, z);
  }

  @Test
  void aStonePastVanillaReachBreaksAfterTheSwingsThatMatchHoldingTheButton() {
    profile.getData().addMasterwork(SkillPickaxes.ID);
    BlockRef stone = stoneAt(6);

    swing();
    assertThat(platform.protection().broken()).isEmpty();
    platform.scheduler().advance(ReachMining.SWING_TICKS);
    swing();

    assertThat(platform.protection().broken()).containsExactly(stone);
  }

  @Test
  void aFailedCrackMarkStillBreaksTheStone() {
    profile.getData().addMasterwork(SkillPickaxes.ID);
    BlockRef stone = stoneAt(6);
    RuntimeException failure = ThrowingPresentation.install(MarkPort.class);

    swing();
    platform.scheduler().advance(ReachMining.SWING_TICKS);
    swing();

    assertThat(platform.protection().broken()).containsExactly(stone);
    assertThat(platform.log().errors()).contains(failure);
  }

  @Test
  void swingingEveryTickMinesNoFasterThanHolding() {
    profile.getData().addMasterwork(SkillPickaxes.ID);
    player.holding(FakeItem.tool("wooden_pickaxe", 59));
    stoneAt(6);
    double perTick = 2D / 1.5D / 30D;
    int ticksToBreak = (int) Math.ceil(1D / perTick);

    for (int tick = 1; tick < ticksToBreak; tick++) {
      swing();
      platform.scheduler().advance(1);
    }
    assertThat(platform.protection().broken()).isEmpty();
    swing();

    assertThat(platform.protection().broken()).hasSize(1);
  }

  @Test
  void blocksWithinVanillaReachOrBeyondTheExtraReachAreLeftAlone() {
    profile.getData().addMasterwork(SkillPickaxes.ID);
    stoneAt(8);

    for (int i = 0; i < 6; i++) {
      swing();
      platform.scheduler().advance(ReachMining.SWING_TICKS);
    }
    assertThat(platform.protection().broken()).isEmpty();

    stoneAt(4);
    for (int i = 0; i < 6; i++) {
      swing();
      platform.scheduler().advance(ReachMining.SWING_TICKS);
    }
    assertThat(platform.protection().broken()).isEmpty();
  }

  @Test
  void withoutTheMasterworkOrWithTheReachAttributeNothingIsMined() {
    stoneAt(6);
    for (int i = 0; i < 4; i++) {
      swing();
      platform.scheduler().advance(ReachMining.SWING_TICKS);
    }
    assertThat(platform.protection().broken()).isEmpty();

    FakePlayer modern = platform.player("Modern", 0.5D, 61D, 0.5D);
    modern.holding(FakeItem.tool("iron_pickaxe", 250));
    modern.setOnGround(true);
    adapt.join(modern).getData().addMasterwork(SkillPickaxes.ID);
    for (int i = 0; i < 4; i++) {
      adapt.post(new PlayerAnimationEvent(modern, PlayerAnimationEvent.Animation.ARM_SWING));
      platform.scheduler().advance(ReachMining.SWING_TICKS);
    }
    assertThat(platform.protection().broken()).isEmpty();
  }

  @Test
  void theBreakSpeedFollowsVanillaToolEfficiencyHasteAndFooting() {
    BlockRef stone = stoneAt(6);
    double iron = ReachMining.breakDelta(player, FakeItem.tool("iron_pickaxe", 250), stone);
    assertThat(iron).isCloseTo(6D / 1.5D / 30D, within(1.0E-9D));

    player.addEffect(EffectInstance.of(Id.minecraft("haste"), 200, 1));
    assertThat(ReachMining.breakDelta(player, FakeItem.tool("iron_pickaxe", 250), stone))
        .isCloseTo(iron * 1.4D, within(1.0E-9D));

    player.removeEffect(Id.minecraft("haste"));
    player.setOnGround(false);
    assertThat(ReachMining.breakDelta(player, FakeItem.tool("iron_pickaxe", 250), stone))
        .isCloseTo(iron / 5D, within(1.0E-9D));
  }
}
