package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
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

/** Every gesture entry point yields to a main-hand item that claims gestures; other events and players do not. */
class MutationEngineGestureClaimTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private FakePlayer other;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    player = platform.player("Crook", 0.5D, 64D, 0.5D);
    other = platform.player("Other", 2.5D, 64D, 0.5D);
    player.holding(GolemItems.crook());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void swapHandsWithTheCrookIsClaimed() {
    assertThat(MutationEngine.claimedGesture(swap(player), player)).isTrue();
  }

  @Test
  void sneakingWithTheCrookIsClaimed() {
    assertThat(MutationEngine.claimedGesture(new PlayerToggleSneakEvent(player, true), player)).isTrue();
    assertThat(MutationEngine.claimedGesture(new PlayerToggleSneakEvent(player, false), player)).isTrue();
  }

  @Test
  void aSneakingLeftClickWithTheCrookIsClaimedButNotAPlainOne() {
    player.setSneaking(true);
    assertThat(MutationEngine.claimedGesture(click(InteractAction.LEFT_CLICK_AIR), player)).isTrue();
    assertThat(MutationEngine.claimedGesture(click(InteractAction.LEFT_CLICK_BLOCK), player)).isTrue();
    assertThat(MutationEngine.claimedGesture(click(InteractAction.RIGHT_CLICK_AIR), player)).isFalse();
    player.setSneaking(false);
    assertThat(MutationEngine.claimedGesture(click(InteractAction.LEFT_CLICK_AIR), player)).isFalse();
  }

  @Test
  void aSneakingScrollWithTheCrookIsClaimedButNotAPlainOne() {
    player.setSneaking(true);
    assertThat(MutationEngine.claimedGesture(new PlayerItemHeldEvent(player, 0, 1), player)).isTrue();
    player.setSneaking(false);
    assertThat(MutationEngine.claimedGesture(new PlayerItemHeldEvent(player, 0, 1), player)).isFalse();
  }

  @Test
  void anUnclaimedItemOrBareHandLeavesEveryGestureFree() {
    player.holding(GolemItems.blankCore());
    assertThat(MutationEngine.claimedGesture(swap(player), player)).isFalse();
    player.holding(FakeItem.empty());
    assertThat(MutationEngine.claimedGesture(swap(player), player)).isFalse();
    player.holding(FakeItem.of("stick"));
    assertThat(MutationEngine.claimedGesture(new PlayerToggleSneakEvent(player, true), player)).isFalse();
  }

  @Test
  void theCrookInTheOffHandClaimsNothing() {
    player.holding(FakeItem.empty());
    player.inventory().setOffHand(GolemItems.crook());
    assertThat(MutationEngine.claimedGesture(swap(player), player)).isFalse();
  }

  @Test
  void anotherPlayersGestureOrNoEventIsNeverClaimed() {
    assertThat(MutationEngine.claimedGesture(swap(other), player)).isFalse();
    assertThat(MutationEngine.claimedGesture(null, player)).isFalse();
  }

  private static PlayerSwapHandItemsEvent swap(FakePlayer who) {
    return new PlayerSwapHandItemsEvent(who, FakeItem.empty(), FakeItem.empty());
  }

  private AdaptEvent click(InteractAction action) {
    return new PlayerInteractEvent(player, action, Hand.MAIN_HAND, player.inventory().mainHand(), null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT);
  }
}
