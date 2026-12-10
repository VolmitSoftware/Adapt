package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.content.skill.SkillChronos;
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

/** A masterworked Instant Recall still spends its clock. */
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
    recall.getConfig().consumeClock = true;
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedRecallSpendsOneClockFromTheHand() {
    FakeItem clocks = FakeItem.of("clock");
    clocks.setAmount(3);
    player.holding(clocks);
    assertThat(recall.masterworked(player)).isTrue();

    assertThat(recall.consumeRecallClock(player)).isTrue();

    assertThat(player.inventory().mainHand().amount()).isEqualTo(2);
  }

  @Test
  void aMasterworkedRecallWithNoClockIsRefused() {
    player.holding(FakeItem.empty());
    assertThat(recall.masterworked(player)).isTrue();

    assertThat(recall.consumeRecallClock(player)).isFalse();
  }
}
