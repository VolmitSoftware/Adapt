package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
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

/** Polymath's boost holds between refreshes and a refresh never stacks a second copy. */
class DiscoveryPolymathRefreshTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void theBoostOutlastsTheRefreshWithASecondToSpare() {
    assertThat(DiscoveryPolymath.MULTIPLIER_DURATION_MILLIS)
        .isGreaterThanOrEqualTo(DiscoveryPolymath.REFRESH_INTERVAL_MILLIS + 1000);
  }

  @Test
  void aRefreshReplacesTheBoostInsteadOfStackingIt() {
    DiscoveryPolymath polymath = adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery").getAdaptations()
        .stream().filter(DiscoveryPolymath.class::isInstance).map(DiscoveryPolymath.class::cast).findFirst().orElseThrow();
    PlayerProfile data = polymath.getPlayer(player);

    DiscoveryXpShare.boost(data, DiscoveryPolymath.ID.toString(), 0.2D, DiscoveryPolymath.MULTIPLIER_DURATION_MILLIS);
    DiscoveryXpShare.boost(data, DiscoveryPolymath.ID.toString(), 0.2D, DiscoveryPolymath.MULTIPLIER_DURATION_MILLIS);

    assertThat(profile.getData().computeXpMultiplier(player)).isCloseTo(1.2D, within(1.0E-9D));
  }
}
