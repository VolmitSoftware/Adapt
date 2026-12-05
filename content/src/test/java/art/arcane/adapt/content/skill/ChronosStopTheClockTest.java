package art.arcane.adapt.content.skill;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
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
import static org.assertj.core.api.Assertions.within;

class ChronosStopTheClockTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillChronos chronos;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Warden", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
    chronos = (SkillChronos) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anAirClickWithTheBottleSpendsTwentyStoredSeconds() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void aSecondStopInsideTheCooldownSpendsNothing() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    airClick();
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(40D, within(1.0E-6D));
  }

  @Test
  void aBottleShortOfTheCostStopsNothing() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(19D));

    assertThat(chronos.stopTheClock(player)).isFalse();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(19D, within(1.0E-6D));
  }

  @Test
  void theKeyPaysFromABottleCarriedAnywhere() {
    masterwork();
    player.inventory().setItem(20, ChronoTimeBottle.withStoredSeconds(25D));

    assertThat(chronos.stopTheClock(player)).isTrue();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().item(20))).isCloseTo(5D, within(1.0E-6D));
  }

  @Test
  void anAirClickDoesNothingWithoutMasterwork() {
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(30D, within(1.0E-6D));
  }

  @Test
  void aStopShowsItsCooldownOnTheNativeHud() {
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    link.grant(player.uuid(), ClientProtocol.HUD);
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(30D));

    airClick();

    assertThat(link.frames()).filteredOn((ServerFrame frame) -> frame instanceof ServerFrame.HudStatus)
        .last().isInstanceOfSatisfying(ServerFrame.HudStatus.class, (ServerFrame.HudStatus status) -> {
          assertThat(status.purpose()).isEqualTo("adapt:status:chronos.masterwork.cooldown");
          assertThat(status.glyph()).isEqualTo(HudGlyph.COOLDOWN);
          assertThat(status.skillId()).isEqualTo("adapt:chronos");
          assertThat(status.durationMillis()).isEqualTo(chronos.getConfig().masterworkStopCooldownMillis);
        });
  }

  @Test
  void aStopInsideTheCooldownSaysWhenItIsReady() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));

    airClick();
    airClick();

    assertThat(player.actionBars()).last().asString().contains("Stop the Clock").contains("ready in");
  }

  @Test
  void aStopWithNoBottleFullEnoughSaysWhatItCosts() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(19D));

    airClick();

    assertThat(player.actionBars()).last().asString().contains("Stop the Clock").contains("20");
  }

  private void airClick() {
    ItemRef bottle = player.inventory().mainHand();
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bottle, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void anUnmasterworkForgetsTheStopsCooldownSoARoundTripStopsAgain() {
    masterwork();
    player.holding(ChronoTimeBottle.withStoredSeconds(60D));
    airClick();

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("chronos"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    airClick();
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(40D, within(1.0E-6D));

    masterwork();
    airClick();

    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(20D, within(1.0E-6D));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("chronos");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), chronos)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
