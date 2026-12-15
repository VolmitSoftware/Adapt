package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.GameMode;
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

/** A masterworked Instant Recall spends stored time and keeps the clock. */
class ChronosInstantRecallMasterworkCostTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private ChronosInstantRecall recall;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Recaller", 0.5D, 61D, 0.5D);
    player.setGameMode(GameMode.SURVIVAL);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    AdaptPlayer profile = adapt.join(player);
    profile.getData().addMasterwork(SkillChronos.ID);
    recall = (ChronosInstantRecall) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ChronosInstantRecall.ID);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void fullRecallSpendsThreeMinutesAcrossBottlesAndKeepsTheClock() {
    player.holding(FakeItem.of("clock"));
    player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(92));
    player.inventory().setItem(12, ChronoTimeBottle.withStoredSeconds(100));
    assertThat(recall.masterworked(player)).isTrue();
    assertThat(recall.payRecall(player, 15000)).isTrue();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(12);
  }

  @Test
  void aShortfallDoesNotPartiallyDrainTheBottle() {
    player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(59));
    assertThat(recall.payRecall(player, 5000)).isFalse();
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(59);
    assertThat(recall.payRecall(player, 3000)).isTrue();
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isEqualTo(23);
  }

  @Test
  void aRecallRestoresTheRecordedHealthWithoutASecondHealthCharge() {
    player.setHealth(16);
    var before = ChronosRecallHistory.snapshotFromPlayer(player, 0);
    player.setHealth(2);
    player.inventory().setItem(4, ChronoTimeBottle.withStoredSeconds(180));
    assertThat(recall.payRecall(player, 15000)).isTrue();
    ChronosRecallHistory.applySnapshotState(player, before);
    assertThat(player.health()).isEqualTo(16);
    assertThat(recall.getRewindDurationMillis(1)).isEqualTo(5000);
    assertThat(recall.getRewindDurationMillis(5)).isEqualTo(15000);
    assertThat(recall.getRewindDurationMillis(100)).isEqualTo(15000);
    assertThat(ChronosRestoration.spendCharge(player.inventory(), Double.NaN)).isFalse();
  }

  @Test
  void fieldTimeDoublesItsMarginalPriceAndRespectsTheCap() {
    var max = ChronosTimeInABottle.Extension.FOUR;
    assertThat(max.affordable(11).seconds).isZero();
    assertThat(max.affordable(12).seconds).isOne();
    assertThat(max.affordable(36).seconds).isEqualTo(2);
    assertThat(max.affordable(179).seconds).isEqualTo(3);
    assertThat(max.affordable(180).cost()).isEqualTo(180);
    assertThat(ChronosTimeInABottle.Extension.ONE.affordable(400).cost()).isEqualTo(12);
    assertThat(ChronosTimeInABottle.Extension.OFF.affordable(400).cost()).isZero();
  }

  @Test
  void priceIsBoundedAndUsesTheLengthOfTheRecordedPath() {
    assertThat(ChronosInstantRecall.price(0)).isZero();
    assertThat(ChronosInstantRecall.price(1)).isEqualTo(12);
    assertThat(ChronosInstantRecall.price(10_000)).isEqualTo(120);
    assertThat(ChronosInstantRecall.price(Long.MAX_VALUE)).isEqualTo(180);
  }
}
