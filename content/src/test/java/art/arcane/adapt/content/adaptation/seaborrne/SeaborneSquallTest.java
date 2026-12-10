package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SeaborneSquallTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer caller;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    caller = platform.player("Caller", 0.5D, 61D, 0.5D);
    caller.holding(FakeItem.tool("trident", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSeaborne.class));
    profile = adapt.join(caller);
  }

  @AfterEach
  void stop() {
    SeaborneWet.forgetAll();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSneakRaiseCallsASquallThatCountsAsRainNearby() {
    masterwork();
    FakePlayer near = platform.player("Near", 6.5D, 61D, 0.5D);
    FakePlayer far = platform.player("Far", 20.5D, 61D, 0.5D);
    assertThat(SeaborneWet.isWet(caller)).isFalse();

    raise(true);

    assertThat(SeaborneWet.isRainingOn(caller)).isTrue();
    assertThat(SeaborneWet.isWet(near)).isTrue();
    assertThat(SeaborneWet.isWet(far)).isFalse();
  }

  @Test
  void aSneakRaiseOnABlockWhoseUseIsDeniedStillCallsASquall() {
    masterwork();

    raiseOn(UseResult.DENY, UseResult.DEFAULT);

    assertThat(SeaborneWet.isRainingOn(caller)).isTrue();
  }

  @Test
  void aSneakRaiseWhoseItemUseIsDeniedCallsNothing() {
    masterwork();

    raiseOn(UseResult.DEFAULT, UseResult.DENY);

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  @Test
  void raisingWithoutSneakingCallsNothing() {
    masterwork();

    raise(false);

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  @Test
  void aSneakRaiseCallsNothingWithoutMasterwork() {
    raise(true);

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  @Test
  void aSquallEndsWhenItsCallerIsForgotten() {
    masterwork();
    raise(true);

    SeaborneWet.forget(caller.uuid());

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  @Test
  void aSecondSquallWaitsForTheCooldown() {
    masterwork();
    raise(true);
    SeaborneWet.forget(caller.uuid());

    raise(true);

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  @Test
  void aSquallEndsWhenItsTimeRunsOut() throws Exception {
    SkillSeaborne seaborne = (SkillSeaborne) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne");
    Object config = seaborne.getConfig();
    Field millis = config.getClass().getDeclaredField("masterworkSquallMillis");
    millis.setAccessible(true);
    millis.setLong(config, 1000L);
    masterwork();
    raise(true);
    assertThat(SeaborneWet.isRainingOn(caller)).isTrue();

    Thread.sleep(1100L);

    assertThat(SeaborneWet.isWet(caller)).isFalse();
  }

  private void raise(boolean sneaking) {
    caller.setSneaking(sneaking);
    adapt.post(new PlayerInteractEvent(caller, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, caller.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** A sneaking right-click on the block ahead with these uses, as a claim plugin that only guards the block leaves it. */
  private void raiseOn(UseResult useBlock, UseResult useItem) {
    caller.setSneaking(true);
    adapt.post(new PlayerInteractEvent(caller, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, caller.inventory().mainHand(),
        platform.world().blockAt(0, 61, 2), BlockFace.NORTH, null, useBlock, useItem));
  }

  @Test
  void anUnmasterworkEndsTheSquallAndItsCooldown() {
    masterwork();
    raise(true);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("seaborne"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    assertThat(SeaborneWet.isWet(caller)).isFalse();
    raise(true);
    assertThat(SeaborneWet.isWet(caller)).isFalse();

    masterwork();
    raise(true);

    assertThat(SeaborneWet.isRainingOn(caller)).isTrue();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("seaborne");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("seaborne"))).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
