package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.preference.PlayerPreferences;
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

/** Item Snatch's control rule: crouched by default, always on when set to automatic. */
class StealthSnatchArmedTest {
  @TempDir
  Path data;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private StealthSnatch snatch;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Thief", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    snatch = (StealthSnatch) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(StealthSnatch.ID);
    profile.getData().getSkillLine("stealth").setAdaptation(snatch, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theDefaultRuleArmsOnlyWhileCrouched() {
    boolean standing = snatch.armed(player);
    player.setSneaking(true);

    assertThat(standing).isFalse();
    assertThat(snatch.armed(player)).isTrue();
  }

  @Test
  void theAutomaticRuleArmsWhileStanding() {
    assertThat(PlayerPreferences.set(snatch, profile, StealthSnatch.CONTROL, StealthSnatch.Control.AUTOMATIC)).isTrue();

    assertThat(snatch.armed(player)).isTrue();
  }
}
